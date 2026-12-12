package com.aura.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.aura.core.brain.AgentEvent
import com.aura.core.brain.AgentHooks
import com.aura.core.brain.AgentLoop
import com.aura.core.brain.AgentOutcome
import com.aura.core.brain.ModelProvider
import com.aura.core.graph.FailureDecision
import com.aura.core.graph.GraphOutcome
import com.aura.core.graph.TaskGraph
import com.aura.core.graph.flattened
import com.aura.core.model.Action
import com.aura.core.model.SafetyRules
import com.aura.core.model.ScreenSnapshot
import com.aura.core.model.TaskOutcome
import com.aura.core.model.TaskStep
import com.aura.core.model.toPrettyString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class AuraAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var taskJob: Job? = null
    private lateinit var overlay: StopOverlay
    private lateinit var observer: AccessibilityScreenObserver
    private lateinit var executor: AccessibilityActionExecutor
    private lateinit var factory: AgentFactory

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = StopOverlay(this) { action -> handleOverlayAction(action) }
        observer = AccessibilityScreenObserver(this)
        executor = AccessibilityActionExecutor(this)
        factory = AgentFactory(observer, executor, AuraRuntime.control)
        instance = this
        AuraRuntime.setServiceConnected(true)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event != null) recording?.onEvent(event)
    }

    private var recording: TapRecorder? = null

    /** Records the user's own taps until STOP REC is pressed. */
    fun startRecording(): Boolean {
        if (taskJob?.isActive == true || recording != null) return false
        recording = TapRecorder(this).also { it.open() } // before the panel, so the panel stays on top
        AuraRuntime.setMessage("Recording your taps")
        overlay.show()
        overlay.setMode(OverlayMode.RECORDING)
        return true
    }

    override fun onInterrupt() {
        stopAutomation()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        stopAutomation()
        instance = null
        AuraRuntime.setServiceConnected(false)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** Snapshot of the active window, or null if unavailable (e.g. protected screens). */
    fun captureSnapshot(): ScreenSnapshot? {
        val root = rootInActiveWindow ?: return null
        return ScreenSnapshot(
            packageName = root.packageName?.toString().orEmpty(),
            timestampMs = System.currentTimeMillis(),
            root = NodeMapper.map(root),
        )
    }

    /** Phase 1 demo: dump the tree, scroll once, dump again and verify the screen changed. */
    fun startDemo() {
        if (taskJob?.isActive == true || recording != null) return
        taskJob = scope.launch {
            AuraRuntime.begin("Settings demo")
            AuraRuntime.initProgress(emptyList())
            overlay.show()
            try {
                delay(2000)
                val before = observer.capture() ?: error("No readable window (protected screen?)")
                AuraRuntime.publishDump(before.toPrettyString())

                val scroll = executor.execute(Action.ScrollForward)
                delay(800)
                val after = observer.capture()
                val changed = after != null && after.root != before.root
                val summary = when {
                    !scroll.success -> "Scroll step: ${scroll.message}"
                    changed -> "Scrolled and verified the screen changed"
                    else -> "Scrolled, but the screen did not change (maybe at the end of the list)"
                }
                AuraRuntime.finish(success = scroll.success, message = summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AuraRuntime.finish(success = false, message = "Failed: ${e.message}")
            } finally {
                overlay.hide()
            }
        }
    }

    /** Phase 2 flat runner, kept for compatibility. The UI now uses [startGraph]. */
    fun startTask(steps: List<TaskStep>) {
        if (steps.isEmpty() || taskJob?.isActive == true || recording != null) return
        taskJob = scope.launch {
            AuraRuntime.begin("task (${steps.size} steps)")
            AuraRuntime.initProgress(steps)
            overlay.show()
            try {
                val runner = factory.createTaskRunner(pause = { delay(it) })
                when (val outcome = runner.run(steps) { AuraRuntime.updateStep(it) }) {
                    TaskOutcome.Completed ->
                        AuraRuntime.finish(true, "All ${steps.size} steps completed and verified")
                    is TaskOutcome.Failed ->
                        AuraRuntime.finish(false, "Step ${outcome.stepIndex + 1} failed: ${outcome.reason}")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AuraRuntime.finish(success = false, message = "Failed: ${e.message}")
            } finally {
                overlay.hide()
            }
        }
    }

    /**
     * Runs a task graph. The caller (UI) is responsible for user approval beforehand.
     * With [holdOnFailure] a failed step pauses the run and asks Retry / Skip / Stop.
     */
    fun startGraph(graph: TaskGraph, holdOnFailure: Boolean) {
        if (graph.roots.isEmpty() || taskJob?.isActive == true || recording != null) return
        taskJob = scope.launch {
            AuraRuntime.begin(graph.title)
            AuraRuntime.initGraph(graph)
            AuraRuntime.control.reset()
            overlay.show()
            val modeJob = launch {
                combine(AuraRuntime.control.paused, AuraRuntime.control.awaitingDecision) { paused, deciding ->
                    when {
                        deciding -> OverlayMode.DECISION
                        paused -> OverlayMode.PAUSED
                        else -> OverlayMode.RUNNING
                    }
                }.collect { overlay.setMode(it) }
            }
            try {
                val runner = factory.createGraphRunner(
                    holdOnFailure = holdOnFailure,
                    pause = { delay(it) },
                    listener = { id, status -> AuraRuntime.updateNode(id, status) },
                )
                when (val outcome = runner.run(graph)) {
                    GraphOutcome.Completed -> AuraRuntime.finish(true, "Task completed")
                    is GraphOutcome.Failed -> {
                        val title = graph.flattened().firstOrNull { it.node.id == outcome.nodeId }?.node?.title ?: outcome.nodeId
                        AuraRuntime.finish(false, "Failed at \"$title\": ${outcome.reason}")
                    }
                    GraphOutcome.Stopped -> AuraRuntime.markStopped()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AuraRuntime.finish(success = false, message = "Failed: ${e.message}")
            } finally {
                modeJob.cancel()
                overlay.hide()
            }
        }
    }

    /**
     * Agent mode: the AI looks at the screen after every step and decides what to do next.
     * The caller (UI) must have the user's consent to send screen text to the AI before calling this.
     */
    fun startAgent(goal: String, provider: ModelProvider, appNames: List<String>, rules: SafetyRules = SafetyRules.EMPTY) {
        if (goal.isBlank() || taskJob?.isActive == true || recording != null) return
        AuraRuntime.clearGraph()
        taskJob = scope.launch {
            AuraRuntime.begin("agent")
            AuraRuntime.initProgress(emptyList())
            AuraRuntime.control.reset()
            AuraRuntime.resetAgentLog()
            overlay.show()
            val modeJob = launch {
                AuraRuntime.control.paused.collect { overlay.setMode(if (it) OverlayMode.PAUSED else OverlayMode.RUNNING) }
            }
            val hooks = object : AgentHooks {
                override fun onEvent(event: AgentEvent) {
                    val prefix = when (event.kind) {
                        AgentEvent.Kind.THINKING -> "..."
                        AgentEvent.Kind.ACTION -> ">"
                        AgentEvent.Kind.RESULT -> "  "
                        AgentEvent.Kind.INFO -> "i"
                        AgentEvent.Kind.ASK -> "?"
                        AgentEvent.Kind.DONE -> "OK"
                        AgentEvent.Kind.FAILED -> "X"
                    }
                    AuraRuntime.logAgent("$prefix ${event.text}")
                    AuraRuntime.setMessage("Agent: ${event.text}")
                }

                override suspend fun approve(action: String, reason: String): Boolean {
                    val answer = askInAura(AgentPrompt.Approve(action, reason))
                    return answer == "yes"
                }

                override suspend fun askUser(question: String): String? = askInAura(AgentPrompt.Question(question))

                override suspend fun beforeStep() {
                    if (AuraRuntime.control.isPaused) AuraRuntime.control.awaitResume()
                }
            }
            try {
                val runner = factory.createTaskRunner(pause = { delay(it) })
                val loop = AgentLoop(provider, observer, runner, appNames, rules = rules)
                when (val outcome = loop.run(goal, hooks)) {
                    is AgentOutcome.Done -> {
                        AuraRuntime.setAgentScript(loop.successfulSteps.joinToString("\n"))
                        AuraRuntime.finish(true, outcome.summary)
                    }
                    is AgentOutcome.Failed -> AuraRuntime.finish(false, outcome.reason)
                    is AgentOutcome.Stopped -> AuraRuntime.finish(false, outcome.reason)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AuraRuntime.finish(success = false, message = "Agent failed: ${e.message}")
            } finally {
                modeJob.cancel()
                overlay.hide()
            }
        }
    }

    /** Brings AURA forward so the user can answer, and waits for the answer. */
    private suspend fun askInAura(prompt: AgentPrompt): String? {
        val target = rootInActiveWindow?.packageName?.toString()
        overlay.setMode(OverlayMode.ASK)
        openAura()
        try {
            val answer = AuraRuntime.requestAgentInput(prompt)
            if (answer != null) returnToApp(target)
            return answer
        } finally {
            overlay.setMode(if (AuraRuntime.control.isPaused) OverlayMode.PAUSED else OverlayMode.RUNNING)
        }
    }

    /** After an answer, waits for the app the agent was using; relaunches it if it does not come back. */
    private suspend fun returnToApp(target: String?) {
        if (target == null || target == packageName) return
        delay(1200)
        if (rootInActiveWindow?.packageName?.toString() == target) return
        val intent = packageManager.getLaunchIntentForPackage(target)
        if (intent != null) {
            runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME) // home screens have no launch intent
        }
        delay(1200)
    }

    private fun openAura() {
        val intent = packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        if (intent != null) runCatching { startActivity(intent) }
    }

    fun stopAutomation() {
        recording?.let {
            recording = null
            it.close()
            AuraRuntime.setRecorded(it.script())
            AuraRuntime.setMessage("Recording finished: see the Script tab")
            if (::overlay.isInitialized) {
                overlay.hide()
                overlay.setMode(OverlayMode.RUNNING)
            }
            openAura()
            return
        }
        taskJob?.cancel()
        taskJob = null
        if (::overlay.isInitialized) overlay.hide()
        AuraRuntime.markStopped()
    }

    private fun handleOverlayAction(action: OverlayAction) {
        val control = AuraRuntime.control
        when (action) {
            OverlayAction.PAUSE -> control.pause()
            OverlayAction.RESUME -> control.resume()
            OverlayAction.SKIP_NEXT -> control.requestSkipNext()
            OverlayAction.RETRY -> control.decide(FailureDecision.RETRY)
            OverlayAction.SKIP -> control.decide(FailureDecision.SKIP)
            OverlayAction.STOP -> stopAutomation()
            OverlayAction.OPEN_APP -> openAura()
            OverlayAction.REC_BACK -> {
                recording?.navigation("back")
                performGlobalAction(GLOBAL_ACTION_BACK)
            }
            OverlayAction.REC_HOME -> {
                recording?.navigation("home")
                performGlobalAction(GLOBAL_ACTION_HOME)
            }
        }
    }

    companion object {
        @Volatile
        var instance: AuraAccessibilityService? = null
            private set
    }
}
