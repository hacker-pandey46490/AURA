package com.aura.core.brain

import com.aura.core.api.ScreenObserver
import com.aura.core.model.SafetyRules
import com.aura.core.model.SensitivityGuard
import com.aura.core.model.TaskRunner
import com.aura.core.model.describe

data class AgentEvent(val kind: Kind, val text: String) {
    enum class Kind { THINKING, ACTION, RESULT, INFO, ASK, DONE, FAILED }
}

/** Things the loop needs from the outside world (UI, overlay). */
interface AgentHooks {
    fun onEvent(event: AgentEvent)

    /** Asks the user to allow a risky step. Return true to allow. */
    suspend fun approve(action: String, reason: String): Boolean

    /** Asks the user a question. Return null if the user chose to stop. */
    suspend fun askUser(question: String): String?

    /** Called before every step; implementations can block here while the user has paused. */
    suspend fun beforeStep() {}
}

sealed interface AgentOutcome {
    data class Done(val summary: String) : AgentOutcome
    data class Failed(val reason: String) : AgentOutcome
    data class Stopped(val reason: String) : AgentOutcome
}

/**
 * Observe -> decide -> act loop. Every turn the AI sees the current screen and picks ONE step.
 * Because it looks again after each step, popups and unexpected screens are handled naturally.
 * Safety: risky steps need approval, the AI can ask the user, steps are capped, and the same
 * step repeated is blocked. Each request is self-contained (goal + short progress + current
 * screen), so the amount of data sent stays small and old screens are never re-sent.
 */
class AgentLoop(
    private val provider: ModelProvider,
    private val observer: ScreenObserver,
    private val runner: TaskRunner,
    private val appNames: List<String> = emptyList(),
    private val maxSteps: Int = 25,
    private val rules: SafetyRules = SafetyRules.EMPTY,
) {
    private val executed = mutableListOf<String>()

    /** Script lines of the steps that ran successfully, so a finished run can be saved and replayed without AI. */
    val successfulSteps: List<String> get() = executed.toList()

    suspend fun run(goal: String, hooks: AgentHooks): AgentOutcome {
        executed.clear()
        val system = ChatMessage(ChatRole.SYSTEM, AgentPrompt.system(appNames))
        val progress = ArrayDeque<String>()
        val recent = ArrayDeque<String>()
        var feedback: String? = null
        var invalidInRow = 0
        var steps = 0

        while (true) {
            hooks.beforeStep()
            if (steps >= maxSteps) return AgentOutcome.Failed("Stopped after $maxSteps steps without finishing")

            hooks.onEvent(AgentEvent(AgentEvent.Kind.THINKING, "Step ${steps + 1}: looking at the screen"))
            val snapshot = observer.capture()
            val screen = ScreenView.render(snapshot)
            val prompt = buildPrompt(goal, progress, screen, feedback)
            feedback = null

            val reply = when (val result = provider.complete(listOf(system, ChatMessage(ChatRole.USER, prompt)))) {
                is ModelResult.Error -> return AgentOutcome.Failed(result.message)
                is ModelResult.Success -> result.text
            }

            when (val decision = AgentReplyParser.parse(reply)) {
                is AgentDecision.Invalid -> {
                    invalidInRow++
                    if (invalidInRow >= 3) {
                        return AgentOutcome.Failed("The AI kept sending replies AURA could not use: ${decision.problem}")
                    }
                    hooks.onEvent(AgentEvent(AgentEvent.Kind.INFO, "AI reply not usable, asking again"))
                    feedback = "Your last reply was not valid: ${decision.problem}. " +
                        "Reply with exactly one line starting with ACT:, DONE:, ASK: or FAIL:."
                }

                is AgentDecision.Done -> {
                    hooks.onEvent(AgentEvent(AgentEvent.Kind.DONE, decision.summary))
                    return AgentOutcome.Done(decision.summary)
                }

                is AgentDecision.Fail -> {
                    hooks.onEvent(AgentEvent(AgentEvent.Kind.FAILED, decision.reason))
                    return AgentOutcome.Failed(decision.reason)
                }

                is AgentDecision.Ask -> {
                    invalidInRow = 0
                    hooks.onEvent(AgentEvent(AgentEvent.Kind.ASK, decision.question))
                    val answer = hooks.askUser(decision.question)
                        ?: return AgentOutcome.Stopped("You stopped the agent instead of answering")
                    progress.addLast("You asked the user: ${decision.question} -> the user answered: $answer")
                    trim(progress)
                }

                is AgentDecision.Act -> {
                    invalidInRow = 0
                    val label = decision.step.action.describe()

                    // Same step on the same screen is a repeat; scrolling that changes the screen is not.
                    val key = decision.line + "\u0000" + screen.hashCode()
                    recent.addLast(key)
                    if (recent.size > 6) recent.removeFirst()
                    val repeats = recent.count { it == key }
                    if (repeats >= 4) {
                        return AgentOutcome.Failed("The agent is going in circles on: $label")
                    }
                    if (repeats == 3) {
                        hooks.onEvent(AgentEvent(AgentEvent.Kind.INFO, "Repeated step blocked: $label"))
                        feedback = "You have already tried \"${decision.line}\" several times. Do something different, ASK, or FAIL."
                        continue
                    }

                    val rule = rules.decide(decision.line.substringBefore(' '), label, snapshot?.packageName)
                    if (rule?.verdict == SafetyRules.Verdict.DENY) {
                        hooks.onEvent(AgentEvent(AgentEvent.Kind.INFO, "Blocked by your rule: ${rule.source}"))
                        feedback = "A rule of the user forbids this step (\"${rule.source}\"). Do not retry it; find another way or FAIL."
                        continue
                    }
                    val reason = when (rule?.verdict) {
                        SafetyRules.Verdict.ALLOW -> null
                        SafetyRules.Verdict.ASK -> "your rule asks about this: ${rule.source}"
                        else -> SensitivityGuard.reason(decision.step) ?: SafetyRules.sensitiveApp(snapshot?.packageName)
                    }
                    if (reason != null && !hooks.approve(label, reason)) {
                        return AgentOutcome.Stopped("You did not allow: $label")
                    }

                    // The approval dialog lives in AURA: never run the approved step on a different app.
                    if (reason != null) {
                        val now = observer.capture()?.packageName
                        if (now == null || now != snapshot?.packageName) {
                            hooks.onEvent(AgentEvent(AgentEvent.Kind.INFO, "App changed after approval, step not run"))
                            feedback = "The approved step was NOT run because another app was in front. Go back to the right screen first."
                            continue
                        }
                    }

                    hooks.onEvent(AgentEvent(AgentEvent.Kind.ACTION, label))
                    val outcome = runner.runStep(decision.step)
                    steps++
                    if (outcome.success) executed += decision.line
                    val verdict = if (outcome.success) "ok" else "FAILED (${outcome.detail})"
                    progress.addLast("${steps}. ${decision.line} -> $verdict")
                    trim(progress)
                    hooks.onEvent(
                        AgentEvent(
                            AgentEvent.Kind.RESULT,
                            if (outcome.success) "ok" else "failed: ${outcome.detail}",
                        ),
                    )
                }
            }
        }
    }

    private fun trim(progress: ArrayDeque<String>) {
        while (progress.size > MAX_PROGRESS) progress.removeFirst()
    }

    private fun buildPrompt(goal: String, progress: List<String>, screen: String, feedback: String?): String =
        buildString {
            append("GOAL: ").append(goal.trim()).append("\n\n")
            append("PROGRESS SO FAR:\n")
            if (progress.isEmpty()) append("(nothing yet)\n") else progress.forEach { append(it).append('\n') }
            feedback?.let { append("\nNOTE: ").append(it).append('\n') }
            append("\nCURRENT SCREEN:\n").append(screen)
            append("\nReply with your next single line (ACT:, DONE:, ASK: or FAIL:).")
        }

    companion object {
        const val MAX_PROGRESS = 15
    }
}
