package com.aura.automation

import com.aura.core.graph.NodeStatus
import com.aura.core.graph.RunControl
import com.aura.core.graph.TaskGraph
import com.aura.core.graph.flattened
import com.aura.core.model.AgentStatus
import com.aura.core.model.StepProgress
import com.aura.core.model.StepState
import com.aura.core.model.StepUpdate
import com.aura.core.model.TaskStep
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Something the agent needs from the user while it works on another app. */
sealed interface AgentPrompt {
    data class Approve(val action: String, val reason: String) : AgentPrompt
    data class Question(val text: String) : AgentPrompt
}

/** Process-wide observable state shared between the service and the UI. */
object AuraRuntime {
    private val _serviceConnected = MutableStateFlow(false)
    private val _status = MutableStateFlow(AgentStatus.IDLE)
    private val _message = MutableStateFlow("Idle")
    private val _dump = MutableStateFlow("")
    private val _steps = MutableStateFlow<List<StepProgress>>(emptyList())
    private val _graph = MutableStateFlow<TaskGraph?>(null)
    private val _nodeStatuses = MutableStateFlow<Map<String, NodeStatus>>(emptyMap())
    private val _agentLog = MutableStateFlow<List<String>>(emptyList())
    private val _agentScript = MutableStateFlow("")
    private val _agentPrompt = MutableStateFlow<AgentPrompt?>(null)
    private val _recorded = MutableStateFlow("")

    /** Script from the last recording, until the Script tab takes it. */
    val recorded: StateFlow<String> = _recorded
    internal fun setRecorded(script: String) { _recorded.value = script }
    fun takeRecorded() { _recorded.value = "" }

    private var agentAnswer: CompletableDeferred<String?>? = null

    val serviceConnected: StateFlow<Boolean> = _serviceConnected
    val status: StateFlow<AgentStatus> = _status
    val message: StateFlow<String> = _message
    val dump: StateFlow<String> = _dump
    val steps: StateFlow<List<StepProgress>> = _steps
    val graph: StateFlow<TaskGraph?> = _graph
    val nodeStatuses: StateFlow<Map<String, NodeStatus>> = _nodeStatuses

    /** Live log of what the agent is doing (typed text is never included). */
    val agentLog: StateFlow<List<String>> = _agentLog

    /** Script of the last finished agent run (empty if none), so the user can save it. */
    val agentScript: StateFlow<String> = _agentScript

    /** Set while the agent waits for the user to answer or approve something. */
    val agentPrompt: StateFlow<AgentPrompt?> = _agentPrompt

    /** Pause / skip / retry controls shared by the UI and the on-screen overlay. */
    val control = RunControl()

    internal fun setServiceConnected(value: Boolean) { _serviceConnected.value = value }

    internal fun begin(label: String) {
        _agentScript.value = ""
        _status.value = AgentStatus.RUNNING
        _message.value = "Running: $label"
    }

    internal fun publishDump(text: String) { _dump.value = text }

    internal fun setMessage(text: String) { _message.value = text }

    internal fun setAgentScript(script: String) { _agentScript.value = script }

    internal fun resetAgentLog() { _agentLog.value = emptyList() }

    internal fun logAgent(line: String) { _agentLog.value = (_agentLog.value + line).takeLast(40) }

    /** Suspends until the UI calls [answerAgent]. Returns null if the user stopped instead. */
    internal suspend fun requestAgentInput(prompt: AgentPrompt): String? {
        val d = CompletableDeferred<String?>()
        agentAnswer = d
        _agentPrompt.value = prompt
        try {
            return d.await()
        } finally {
            _agentPrompt.value = null
            agentAnswer = null
        }
    }

    /** Called by the UI: the answer text, "yes" for an approval, or null to stop the agent. */
    fun answerAgent(answer: String?) { agentAnswer?.complete(answer) }

    internal fun initProgress(steps: List<TaskStep>) {
        _steps.value = steps.map { StepProgress(it.label, StepState.PENDING, "", 0) }
    }

    internal fun updateStep(update: StepUpdate) {
        val list = _steps.value.toMutableList()
        if (update.index in list.indices) {
            list[update.index] = list[update.index].copy(
                state = update.state,
                detail = update.detail,
                attempts = update.attempts,
            )
            _steps.value = list
        }
    }

    internal fun initGraph(graph: TaskGraph) {
        _graph.value = graph
        _nodeStatuses.value = graph.flattened().associate { it.node.id to NodeStatus() }
    }

    internal fun updateNode(id: String, status: NodeStatus) {
        _nodeStatuses.value = _nodeStatuses.value + (id to status)
    }

    /** Clears the displayed tree (ignored while a task is running). */
    fun clearGraph() {
        if (_status.value != AgentStatus.RUNNING) {
            _graph.value = null
            _nodeStatuses.value = emptyMap()
        }
    }

    internal fun finish(success: Boolean, message: String) {
        _status.value = if (success) AgentStatus.COMPLETED else AgentStatus.FAILED
        _message.value = message
    }

    internal fun markStopped() {
        if (_status.value == AgentStatus.RUNNING) {
            _status.value = AgentStatus.STOPPED
            _message.value = "Stopped by user"
            _steps.value = _steps.value.map {
                if (it.state == StepState.RUNNING) it.copy(state = StepState.FAILED, detail = "Stopped") else it
            }
            _nodeStatuses.value = _nodeStatuses.value.mapValues { (_, st) ->
                if (st.state == StepState.RUNNING || st.state == StepState.WAITING) {
                    st.copy(state = StepState.FAILED, detail = "Stopped")
                } else {
                    st
                }
            }
        }
    }
}
