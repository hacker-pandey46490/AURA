package com.aura.core.brain

import com.aura.core.api.ActionExecutor
import com.aura.core.api.ScreenObserver
import com.aura.core.model.Action
import com.aura.core.model.ActionResult
import com.aura.core.model.Bounds
import com.aura.core.model.ScreenSnapshot
import com.aura.core.model.TaskRunner
import com.aura.core.model.UiNode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private fun node(
    text: String? = null,
    desc: String? = null,
    id: String? = null,
    clickable: Boolean = false,
    editable: Boolean = false,
    children: List<UiNode> = emptyList(),
) = UiNode("android.widget.View", text, desc, id, Bounds(0, 0, 1, 1), clickable, false, editable, true, children)

private fun screen(vararg nodes: UiNode, pkg: String = "com.test") =
    ScreenSnapshot(pkg, 0L, node(children = nodes.toList()))

private class FakeObserver(private val screens: List<ScreenSnapshot>) : ScreenObserver {
    var calls = 0
    override suspend fun capture(): ScreenSnapshot? = screens[minOf(calls++, screens.lastIndex)]
}

private class FakeExecutor(private val ok: Boolean = true) : ActionExecutor {
    val actions = mutableListOf<Action>()
    override suspend fun execute(action: Action): ActionResult {
        actions += action
        return ActionResult(ok, if (ok) "done" else "no such element")
    }
}

private class Scripted(private val replies: List<String>) : ModelProvider {
    val prompts = mutableListOf<String>()
    override suspend fun complete(messages: List<ChatMessage>): ModelResult {
        prompts += messages.last().content
        return ModelResult.Success(replies[minOf(prompts.size - 1, replies.lastIndex)])
    }
}

private class FakeHooks(private val allow: Boolean = true, private val answer: String? = "Anna") : AgentHooks {
    val events = mutableListOf<AgentEvent>()
    val approvals = mutableListOf<String>()
    override fun onEvent(event: AgentEvent) { events += event }
    override suspend fun approve(action: String, reason: String): Boolean {
        approvals += action
        return allow
    }
    override suspend fun askUser(question: String): String? = answer
}

class AgentLoopTest {
    private val idle = screen(node(text = "Wi-Fi", clickable = true))

    private fun loop(provider: ModelProvider, exec: FakeExecutor, observer: FakeObserver, maxSteps: Int = 25) =
        AgentLoop(provider, observer, TaskRunner(observer, exec, pause = {}, settleMs = 0, retryDelayMs = 0), maxSteps = maxSteps)

    @Test
    fun actsThenFinishes() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val provider = Scripted(listOf("ACT: click text:Wi-Fi", "DONE: Opened Wi-Fi"))
        val outcome = loop(provider, exec, FakeObserver(listOf(idle))).run("open wifi", FakeHooks())
        assertEquals(AgentOutcome.Done("Opened Wi-Fi"), outcome)
        assertEquals(1, exec.actions.size)
        assertTrue(provider.prompts[1].contains("1. click text:Wi-Fi -> ok"))
    }

    @Test
    fun successfulStepsCanBeSavedAsAScript() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val provider = Scripted(listOf("ACT: launch Settings", "ACT: click text:Wi-Fi", "DONE: ok"))
        val l = loop(provider, exec, FakeObserver(listOf(idle)))
        l.run("open wifi", FakeHooks())
        assertEquals(listOf("launch Settings", "click text:Wi-Fi"), l.successfulSteps)

        val failing = loop(Scripted(listOf("ACT: click text:Nope", "FAIL: x")), FakeExecutor(ok = false), FakeObserver(listOf(idle)))
        failing.run("x", FakeHooks())
        assertTrue(failing.successfulSteps.isEmpty())
    }

    @Test
    fun answerToAQuestionReachesTheNextPrompt() = runBlocking<Unit> {
        val provider = Scripted(listOf("ASK: Which contact?", "DONE: ok"))
        val outcome = loop(provider, FakeExecutor(), FakeObserver(listOf(idle))).run("call someone", FakeHooks(answer = "Anna"))
        assertTrue(outcome is AgentOutcome.Done)
        assertTrue(provider.prompts[1].contains("Which contact? -> the user answered: Anna"))
    }

    @Test
    fun stoppingAtAQuestionStopsTheAgent() = runBlocking<Unit> {
        val provider = Scripted(listOf("ASK: Which contact?"))
        val outcome = loop(provider, FakeExecutor(), FakeObserver(listOf(idle))).run("call", FakeHooks(answer = null))
        assertTrue(outcome is AgentOutcome.Stopped)
    }

    @Test
    fun riskyStepNeedsApproval() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val hooks = FakeHooks(allow = false)
        val provider = Scripted(listOf("ACT: click text:Send", "DONE: x"))
        val outcome = loop(provider, exec, FakeObserver(listOf(idle))).run("send it", hooks)
        assertTrue(outcome is AgentOutcome.Stopped)
        assertEquals(1, hooks.approvals.size)
        assertTrue(exec.actions.isEmpty())
    }

    @Test
    fun approvedRiskyStepRuns() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val provider = Scripted(listOf("ACT: click text:Send", "DONE: sent"))
        val outcome = loop(provider, exec, FakeObserver(listOf(idle))).run("send it", FakeHooks(allow = true))
        assertTrue(outcome is AgentOutcome.Done)
        assertEquals(1, exec.actions.size)
    }

    @Test
    fun approvedStepIsNotRunOnAnotherApp() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val screens = listOf(idle, screen(node(text = "Send", clickable = true), pkg = "com.aura.app"))
        val provider = Scripted(listOf("ACT: click text:Send", "FAIL: x"))
        loop(provider, exec, FakeObserver(screens)).run("send it", FakeHooks(allow = true))
        assertTrue(exec.actions.isEmpty())
        assertTrue(provider.prompts[1].contains("NOT run"))
    }

    @Test
    fun denyRuleBlocksTheStep() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val provider = Scripted(listOf("ACT: click text:Pay", "FAIL: x"))
        val rules = com.aura.core.model.SafetyRules.parse("deny click matching Pay")
        val observer = FakeObserver(listOf(idle))
        AgentLoop(provider, observer, TaskRunner(observer, exec, pause = {}, settleMs = 0, retryDelayMs = 0), rules = rules)
            .run("pay", FakeHooks(allow = true))
        assertTrue(exec.actions.isEmpty())
        assertTrue(provider.prompts[1].contains("forbids"))
    }

    @Test
    fun failedActionIsReportedBackToTheModel() = runBlocking<Unit> {
        val provider = Scripted(listOf("ACT: click text:Nope", "FAIL: not found"))
        val outcome = loop(provider, FakeExecutor(ok = false), FakeObserver(listOf(idle))).run("x", FakeHooks())
        assertEquals(AgentOutcome.Failed("not found"), outcome)
        assertTrue(provider.prompts[1].contains("FAILED"))
    }

    @Test
    fun invalidRepliesGiveUpAfterThree() = runBlocking<Unit> {
        val provider = Scripted(listOf("I think you should tap settings"))
        val outcome = loop(provider, FakeExecutor(), FakeObserver(listOf(idle))).run("x", FakeHooks())
        assertTrue(outcome is AgentOutcome.Failed)
        assertEquals(3, provider.prompts.size)
        assertTrue(provider.prompts[1].contains("NOTE: Your last reply was not valid"))
    }

    @Test
    fun repeatingTheSameStepOnTheSameScreenIsStopped() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val provider = Scripted(listOf("ACT: click text:Wi-Fi"))
        val outcome = loop(provider, exec, FakeObserver(listOf(idle))).run("x", FakeHooks())
        assertTrue(outcome is AgentOutcome.Failed)
        assertEquals(2, exec.actions.size)
    }

    @Test
    fun scrollingThatChangesTheScreenIsNotARepeat() = runBlocking<Unit> {
        val exec = FakeExecutor()
        val screens = (1..30).map { screen(node(text = "Item $it", clickable = true)) }
        val provider = Scripted(List(6) { "ACT: scroll forward" } + "DONE: found it")
        val outcome = loop(provider, exec, FakeObserver(screens)).run("x", FakeHooks())
        assertTrue(outcome is AgentOutcome.Done)
        assertEquals(6, exec.actions.size)
    }

    @Test
    fun stepLimitStopsALongRun() = runBlocking<Unit> {
        val screens = (1..10).map { screen(node(text = "Item $it", clickable = true)) }
        val provider = Scripted(listOf("ACT: scroll forward"))
        val outcome = loop(provider, FakeExecutor(), FakeObserver(screens), maxSteps = 3).run("x", FakeHooks())
        assertTrue(outcome is AgentOutcome.Failed)
    }

    @Test
    fun modelErrorEndsTheRun() = runBlocking<Unit> {
        val provider = object : ModelProvider {
            override suspend fun complete(messages: List<ChatMessage>) = ModelResult.Error("busy")
        }
        val outcome = loop(provider, FakeExecutor(), FakeObserver(listOf(idle))).run("x", FakeHooks())
        assertEquals(AgentOutcome.Failed("busy"), outcome)
    }

    @Test
    fun parserHandlesAllReplyKinds() {
        assertTrue(AgentReplyParser.parse("ACT: back") is AgentDecision.Act)
        assertTrue(AgentReplyParser.parse("act: launch Settings") is AgentDecision.Act)
        assertEquals(AgentDecision.Done("fine"), AgentReplyParser.parse("DONE: fine"))
        assertEquals(AgentDecision.Ask("who?"), AgentReplyParser.parse("```\nASK: who?\n```"))
        assertEquals(AgentDecision.Fail("no"), AgentReplyParser.parse("Sure!\nFAIL: no"))
        assertTrue(AgentReplyParser.parse("ACT: fly away") is AgentDecision.Invalid)
        assertTrue(AgentReplyParser.parse("hello") is AgentDecision.Invalid)
        assertTrue(AgentReplyParser.parse("") is AgentDecision.Invalid)
    }

    @Test
    fun screenViewHidesTypedTextAndLimitsSize() {
        val s = screen(
            node(text = "my secret card", editable = true, id = "app:id/field"),
            node(text = "Search", clickable = true),
            node(text = "<redacted>", editable = true),
        )
        val view = ScreenView.render(s)
        assertFalse(view.contains("my secret card"))
        assertTrue(view.contains("[input] (has text)"))
        assertTrue(view.contains("id=field"))
        assertTrue(view.contains("\"Search\""))

        val many = screen(*Array(500) { node(text = "Row number $it", clickable = true) })
        val small = ScreenView.render(many, maxChars = 500)
        assertTrue(small.length < 700)
        assertTrue(small.contains("more elements not shown"))
        assertTrue(ScreenView.render(null).contains("could not be read"))
    }
}
