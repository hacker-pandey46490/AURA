package com.aura.app

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import com.aura.automation.AgentPrompt
import com.aura.automation.AuraAccessibilityService
import com.aura.automation.AuraRuntime
import com.aura.core.brain.ChatMessage
import com.aura.core.brain.ChatRole
import com.aura.core.brain.ModelResult
import com.aura.core.brain.PlanResult
import com.aura.core.brain.PlannerPrompt
import com.aura.core.brain.PlannerSession
import com.aura.core.brain.ProviderKind
import com.aura.core.graph.ActionNode
import com.aura.core.graph.FailureDecision
import com.aura.core.graph.FlatNode
import com.aura.core.graph.GraphScriptParser
import com.aura.core.graph.NodeStatus
import com.aura.core.graph.TaskGraph
import com.aura.core.graph.flattened
import com.aura.core.graph.kind
import com.aura.core.model.AgentStatus
import com.aura.core.model.SensitivityGuard
import com.aura.core.model.StepState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val SAMPLE_SCRIPT = """# One step per line. Add '=> changed' to verify a step.
launch Settings => pkg:com.android.settings
wait 1500
repeat 2
  scroll forward => changed
  optional scroll forward
end
group Return to top
  scroll backward => changed
  optional scroll backward
end"""

@Composable
fun HomeScreen(
    onOpenAccessibility: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onRunDemo: () -> Unit,
    onStartGraph: (TaskGraph, Boolean) -> Unit,
    onStartAgent: (String) -> Unit,
    onStop: () -> Unit,
    settingsStore: AiSettingsStore,
    scriptStore: ScriptStore,
    appNames: () -> List<String>,
) {
    val agentPrompt by AuraRuntime.agentPrompt.collectAsState()
    val connected by AuraRuntime.serviceConnected.collectAsState()
    val status by AuraRuntime.status.collectAsState()
    val message by AuraRuntime.message.collectAsState()
    var tab by rememberSaveable { mutableIntStateOf(0) }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().systemBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("AURA", style = MaterialTheme.typography.headlineMedium)
                Text("Service: " + (if (connected) "connected" else "not enabled") + "   |   $status", fontSize = 14.sp)
                Text(message, fontSize = 13.sp, color = Color.Gray)

                if (!connected) {
                    Text("1. Tap App info > menu > Allow restricted settings.\n2. Enable \"AURA Agent\" under Accessibility.")
                    OutlinedButton(onClick = onOpenAppInfo, modifier = Modifier.fillMaxWidth()) { Text("Open app info") }
                    Button(onClick = onOpenAccessibility, modifier = Modifier.fillMaxWidth()) { Text("Open accessibility settings") }
                } else {
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Ask") })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Script") })
                        Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Demo") })
                    }
                    when (tab) {
                        0 -> AskTab(status, settingsStore, scriptStore, appNames, onStartGraph, onStartAgent, onStop)
                        1 -> ScriptTab(status, scriptStore, onStartGraph, onStop)
                        else -> DemoTab(onRunDemo, onStop)
                    }
                }
            }
            agentPrompt?.let { AgentPromptDialog(it) }
        }
    }
}

// ---- Ask tab ----------------------------------------------------------------------------------

@Composable
private fun ColumnScope.AskTab(
    status: AgentStatus,
    settingsStore: AiSettingsStore,
    scriptStore: ScriptStore,
    appNames: () -> List<String>,
    onStartGraph: (TaskGraph, Boolean) -> Unit,
    onStartAgent: (String) -> Unit,
    onStop: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var request by rememberSaveable { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var question by remember { mutableStateOf<String?>(null) }
    var thinking by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var session by remember { mutableStateOf<PlannerSession?>(null) }
    var pending by remember { mutableStateOf<TaskGraph?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var planJob by remember { mutableStateOf<Job?>(null) }
    var showBackup by remember { mutableStateOf(false) }
    var agentMode by rememberSaveable { mutableStateOf(false) }
    var showConsent by remember { mutableStateOf(false) }
    val agentLog by AuraRuntime.agentLog.collectAsState()
    val agentScript by AuraRuntime.agentScript.collectAsState()
    var saveName by remember { mutableStateOf<String?>(null) }
    var savedNotice by remember { mutableStateOf<String?>(null) }
    var seconds by remember { mutableIntStateOf(0) }
    val running = status == AgentStatus.RUNNING
    val estimateMs = remember(thinking) { settingsStore.estimateMs() }

    LaunchedEffect(thinking) {
        seconds = 0
        while (thinking) {
            delay(1000)
            seconds++
        }
    }

    fun submit(text: String, startNew: Boolean) {
        val settings = settingsStore.load()
        if (!settings.isConfigured) {
            problem = "Set up the AI first: tap \"AI settings\"."
            showSettings = true
            return
        }
        val existing = session
        val current = if (startNew || existing == null) {
            PlannerSession(createProvider(settings), if (settings.shareAppNames) appNames() else emptyList())
        } else {
            existing
        }
        session = current
        thinking = true
        problem = null
        val started = System.currentTimeMillis()
        planJob = scope.launch {
            val result = current.send(text)
            thinking = false
            if (result !is PlanResult.Failure) {
                settingsStore.recordResponseMs(System.currentTimeMillis() - started)
            }
            when (result) {
                is PlanResult.Plan -> {
                    question = null
                    session = null
                    pending = result.graph
                }
                is PlanResult.Question -> {
                    question = result.text
                    answer = ""
                }
                is PlanResult.Failure -> {
                    question = null
                    session = null
                    problem = result.message
                }
            }
        }
    }

    OutlinedTextField(
        value = request,
        onValueChange = { request = it },
        label = { Text("What should I do?") },
        minLines = 2,
        maxLines = 4,
        enabled = !thinking && !running,
        modifier = Modifier.fillMaxWidth(),
    )
    if (!running) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Switch(
                checked = agentMode,
                onCheckedChange = { on ->
                    if (on && !settingsStore.agentConsent()) {
                        showConsent = true
                    } else {
                        agentMode = on
                    }
                },
                enabled = !thinking,
            )
            Text("Agent mode: the AI looks at the screen as it works", fontSize = 13.sp)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (running) {
            RunButtons(onStop)
        } else if (agentMode) {
            Button(
                onClick = {
                    val settings = settingsStore.load()
                    if (!settings.isConfigured) {
                        problem = "Set up the AI first: tap \"AI settings\"."
                        showSettings = true
                    } else {
                        problem = null
                        onStartAgent(request)
                    }
                },
                enabled = request.isNotBlank() && !thinking,
            ) { Text("Start agent") }
            TextButton(onClick = { showSettings = true }) { Text("AI settings") }
        } else {
            Button(
                onClick = { submit(request, true) },
                enabled = request.isNotBlank() && !thinking,
            ) { Text("Make a plan") }
            TextButton(onClick = { showSettings = true }) { Text("AI settings") }
        }
    }
    if (!running && !agentMode) {
        TextButton(onClick = { showBackup = true }) { Text("No AI or it failed? Use a chat app instead") }
    }
    if (agentLog.isNotEmpty() && (agentMode || running)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).weight(1f, fill = false)) {
            agentLog.takeLast(15).forEach { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
    }
    if (!running && status == AgentStatus.COMPLETED && agentScript.isNotBlank()) {
        Text(
            "Finished. Save this run as a script to repeat it later without the AI (no quota used).",
            fontSize = 12.sp,
            color = Color.Gray,
        )
        Button(onClick = { saveName = request.trim().take(30).ifEmpty { "Agent task" } }) { Text("Save as script") }
    }
    savedNotice?.let { Text(it, fontSize = 12.sp, color = Color.Gray) }
    saveName?.let { initial ->
        NameDialog(
            title = "Save as script",
            initial = initial,
            onSave = { n ->
                val ok = scriptStore.save(n, agentScript)
                savedNotice = if (ok) "Saved \"${n.trim()}\". Run it from Script tab > My scripts." else "Could not save the script."
                saveName = null
            },
            onCancel = { saveName = null },
        )
    }
    if (thinking) {
        val estimateSeconds = estimateMs?.let { (it / 1000).toInt().coerceAtLeast(1) }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Thinking... ${seconds}s", color = Color.Gray)
            TextButton(onClick = {
                planJob?.cancel()
                planJob = null
                thinking = false
                session = null
                problem = "Cancelled."
            }) { Text("Cancel") }
        }
        Text(
            if (estimateSeconds != null) "Usually takes about ${estimateSeconds}s" else "First request: no time estimate yet",
            fontSize = 12.sp,
            color = Color.Gray,
        )
        if (estimateSeconds != null) {
            LinearProgressIndicator(
                progress = { (seconds.toFloat() / estimateSeconds).coerceIn(0f, 0.95f) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        if (seconds >= maxOf(20, (estimateSeconds ?: 15) * 2)) {
            Text(
                "Taking longer than usual. The free model may be busy: Cancel and retry, use a lighter model, or use a chat app instead.",
                fontSize = 12.sp,
                color = Color.Gray,
            )
        }
    }
    problem?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
    question?.let { q ->
        Text(q, style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(
            value = answer,
            onValueChange = { answer = it },
            label = { Text("Your answer") },
            enabled = !thinking,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { submit(answer, false) }, enabled = answer.isNotBlank() && !thinking) { Text("Send answer") }
    }

    TaskTree()

    pending?.let { g ->
        PlanReviewDialog(
            graph = g,
            onConfirm = {
                pending = null
                onStartGraph(g, true)
            },
            onCancel = { pending = null },
        )
    }
    if (showSettings) {
        AiSettingsDialog(settingsStore) { showSettings = false }
    }
    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text("Let the AI see your screen?") },
            text = {
                Text(
                    "In agent mode, AURA sends the text it can read on your screen (button names, labels, " +
                        "messages and other text shown) to the AI service you set up, after every step.\n\n" +
                        "Password fields are never read, and text typed into input fields is not sent. " +
                        "But anything else on the screen can be, so do not use agent mode on screens " +
                        "showing private information such as banking or medical details.\n\n" +
                        "Risky steps (send, pay, delete) always ask you first. You can stop at any time.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    settingsStore.setAgentConsent(true)
                    agentMode = true
                    showConsent = false
                }) { Text("I understand, turn on") }
            },
            dismissButton = { TextButton(onClick = { showConsent = false }) { Text("Cancel") } },
        )
    }
    if (showBackup) {
        ChatBackupDialog(
            request = request,
            settingsStore = settingsStore,
            appNames = appNames,
            onPlan = { g ->
                showBackup = false
                pending = g
            },
            onClose = { showBackup = false },
        )
    }
}

@Composable
private fun NameDialog(title: String, initial: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = name.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

/** Shown whenever the agent needs the user: approve a risky step, or answer a question. */
@Composable
private fun AgentPromptDialog(prompt: AgentPrompt) {
    val activity = LocalContext.current as? Activity
    // Send the answer, then get AURA out of the way so the agent sees the other app again.
    fun reply(value: String) {
        AuraRuntime.answerAgent(value)
        activity?.moveTaskToBack(true)
    }
    when (prompt) {
        is AgentPrompt.Approve -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Allow this step?") },
            text = {
                Text("The agent wants to: ${prompt.action}\n\nWhy it needs your OK: ${prompt.reason}. It may send, pay, delete or change something.")
            },
            confirmButton = { TextButton(onClick = { reply("yes") }) { Text("Allow") } },
            dismissButton = { TextButton(onClick = { AuraRuntime.answerAgent(null) }) { Text("Stop agent") } },
        )
        is AgentPrompt.Question -> {
            var text by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = {},
                title = { Text("The agent has a question") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(prompt.text)
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Your answer") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("Do not type passwords or codes here: they would be sent to the AI.", fontSize = 12.sp, color = Color.Gray)
                    }
                },
                confirmButton = {
                    TextButton(onClick = { reply(text) }, enabled = text.isNotBlank()) { Text("Send") }
                },
                dismissButton = { TextButton(onClick = { AuraRuntime.answerAgent(null) }) { Text("Stop agent") } },
            )
        }
    }
}

/** Backup path when the API is not available: ask a chat app, then paste its plan back here. */
@Composable
private fun ChatBackupDialog(
    request: String,
    settingsStore: AiSettingsStore,
    appNames: () -> List<String>,
    onPlan: (TaskGraph) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var pasted by remember { mutableStateOf("") }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var info by remember { mutableStateOf("") }

    fun open(app: ChatApp) {
        val names = if (settingsStore.load().shareAppNames) appNames() else emptyList()
        val prompt = PlannerPrompt.manualPrompt(request, names)
        clipboard.setText(AnnotatedString(prompt))
        info = if (shareToChatApp(context, app, prompt)) {
            "Opened. The instructions are also copied: if the chat box is empty, long-press it and tap Paste."
        } else {
            "No app could open it. The instructions are copied: paste them into any chat app."
        }
    }

    fun check() {
        val cleaned = PlannerSession.cleanReply(pasted)
        if (cleaned.startsWith("ASK:", ignoreCase = true)) {
            errors = listOf("The chat app asked a question. Answer it there, then paste the final script here.")
            return
        }
        val parsed = GraphScriptParser.parse(cleaned, request.trim().take(40).ifEmpty { "Task" })
        errors = when {
            parsed.errors.isNotEmpty() -> parsed.errors
            parsed.graph.roots.isEmpty() -> listOf("No steps found. Paste only the script.")
            else -> emptyList()
        }
        if (errors.isEmpty()) onPlan(parsed.graph)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Use a chat app instead") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (request.isBlank()) {
                    Text(
                        "First type what you want in the Ask box, then come back here.",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                    )
                }
                Text("1. Open a chat app. Your request and AURA's instructions go into its chat box (and are copied).", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = request.isNotBlank(), onClick = { open(ChatApp.CHATGPT) }) { Text("ChatGPT") }
                    OutlinedButton(enabled = request.isNotBlank(), onClick = { open(ChatApp.CLAUDE) }) { Text("Claude") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(enabled = request.isNotBlank(), onClick = { open(ChatApp.GEMINI) }) { Text("Gemini") }
                    OutlinedButton(enabled = request.isNotBlank(), onClick = { open(ChatApp.OTHER) }) { Text("Other...") }
                }
                if (info.isNotEmpty()) Text(info, fontSize = 12.sp, color = Color.Gray)
                Text("2. Send it. When the chat app answers, copy the script (use its Copy button).", fontSize = 13.sp)
                Text("3. Come back to AURA, paste it below and tap Check plan.", fontSize = 13.sp)
                OutlinedTextField(
                    value = pasted,
                    onValueChange = { pasted = it },
                    label = { Text("Paste the plan here") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pasted = clipboard.getText()?.text.orEmpty() }) { Text("Paste") }
                    Button(enabled = pasted.isNotBlank(), onClick = { check() }) { Text("Check plan") }
                }
                errors.forEach { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}

@Composable
private fun AiSettingsDialog(store: AiSettingsStore, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(store.load()) }
    var testResult by remember { mutableStateOf("") }
    var testing by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("AI settings") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = {
                        draft = if (draft.kind == ProviderKind.ANTHROPIC) {
                            draft.copy(kind = ProviderKind.OPENAI_COMPATIBLE, model = "")
                        } else {
                            draft.copy(kind = ProviderKind.ANTHROPIC, model = "claude-sonnet-5-5")
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(draft.kind.displayName + "  (tap to switch)", fontSize = 12.sp) }
                if (draft.kind == ProviderKind.OPENAI_COMPATIBLE) {
                    OutlinedTextField(
                        value = draft.baseUrl,
                        onValueChange = { draft = draft.copy(baseUrl = it) },
                        label = { Text("Server URL") },
                        singleLine = true,
                    )
                }
                OutlinedTextField(
                    value = draft.model,
                    onValueChange = { draft = draft.copy(model = it) },
                    label = { Text("Model name") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = draft.apiKey,
                    onValueChange = { draft = draft.copy(apiKey = it) },
                    label = { Text("API key (stored encrypted)") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = draft.shareAppNames, onCheckedChange = { draft = draft.copy(shareAppNames = it) })
                    Text("Share my installed app names with the AI", fontSize = 13.sp)
                }
                OutlinedTextField(
                    value = draft.rules,
                    onValueChange = { draft = draft.copy(rules = it) },
                    label = { Text("Safety rules for the agent (one per line)") },
                    placeholder = { Text("deny * in com.*bank*\nask type matching (?i)password") },
                    minLines = 2,
                )
                Text(
                    "Your request (and app names, if shared) is sent to this AI service. Screen contents are not sent.",
                    fontSize = 12.sp,
                    color = Color.Gray,
                )
                TextButton(
                    enabled = !testing && draft.isConfigured,
                    onClick = {
                        testing = true
                        testResult = "Testing..."
                        scope.launch {
                            val reply = createProvider(draft).complete(
                                listOf(ChatMessage(ChatRole.USER, "Reply with the single word OK.")),
                            )
                            testResult = when (reply) {
                                is ModelResult.Success -> "Works: " + reply.text.trim().take(40)
                                is ModelResult.Error -> "Failed: " + reply.message
                            }
                            testing = false
                        }
                    },
                ) { Text("Test connection") }
                if (testResult.isNotEmpty()) Text(testResult, fontSize = 12.sp)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                store.save(draft)
                onClose()
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

// ---- Script tab (advanced) ---------------------------------------------------------------------

@Composable
private fun ColumnScope.ScriptTab(
    status: AgentStatus,
    scriptStore: ScriptStore,
    onStartGraph: (TaskGraph, Boolean) -> Unit,
    onStop: () -> Unit,
) {
    var script by rememberSaveable { mutableStateOf(SAMPLE_SCRIPT) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var pending by remember { mutableStateOf<TaskGraph?>(null) }
    var holdOnFailure by rememberSaveable { mutableStateOf(true) }
    var saved by remember { mutableStateOf(scriptStore.list()) }
    var showLibrary by remember { mutableStateOf(false) }
    var saveName by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val recorded by AuraRuntime.recorded.collectAsState()
    LaunchedEffect(recorded) {
        if (recorded.isNotEmpty()) {
            script = recorded
            AuraRuntime.takeRecorded()
        }
    }
    val running = status == AgentStatus.RUNNING

    OutlinedTextField(
        value = script,
        onValueChange = { script = it },
        label = { Text("Task script") },
        minLines = 4,
        maxLines = 5,
        modifier = Modifier.fillMaxWidth(),
        textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Switch(checked = holdOnFailure, onCheckedChange = { holdOnFailure = it })
        Text("Ask me (Retry / Skip / Stop) when a step fails", fontSize = 13.sp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (running) {
            RunButtons(onStop)
        } else {
            Button(onClick = {
                val result = GraphScriptParser.parse(script)
                val g = result.graph
                when {
                    result.errors.isNotEmpty() -> {
                        errors = result.errors
                        AuraRuntime.clearGraph()
                    }
                    g.roots.isEmpty() -> {
                        errors = listOf("The script has no steps")
                        AuraRuntime.clearGraph()
                    }
                    else -> {
                        errors = emptyList()
                        pending = g
                    }
                }
            }) { Text("Review & run") }
            TextButton(onClick = { saveName = "" }) { Text("Save") }
            TextButton(onClick = { showLibrary = true }) { Text("My scripts (${saved.size})") }
        }
    }
    if (!running) {
        OutlinedButton(onClick = {
            if (AuraAccessibilityService.instance?.startRecording() == true) {
                context.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            }
        }) { Text("Record my taps") }
    }
    errors.forEach { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
    saveName?.let { initial ->
        NameDialog(
            title = "Save script",
            initial = initial,
            onSave = { n ->
                scriptStore.save(n, script)
                saved = scriptStore.list()
                saveName = null
            },
            onCancel = { saveName = null },
        )
    }
    if (showLibrary) {
        AlertDialog(
            onDismissRequest = { showLibrary = false },
            title = { Text("My scripts") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (saved.isEmpty()) {
                        Text("Nothing saved yet. Write a script and tap Save, or save a finished agent run from the Ask tab.", fontSize = 13.sp)
                    }
                    saved.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(item.name, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                script = item.script
                                showLibrary = false
                            }) { Text("Load") }
                            TextButton(onClick = {
                                scriptStore.delete(item.name)
                                saved = scriptStore.list()
                            }) { Text("Delete") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLibrary = false }) { Text("Close") } },
        )
    }

    TaskTree()

    pending?.let { g ->
        PlanReviewDialog(
            graph = g,
            onConfirm = {
                pending = null
                onStartGraph(g, holdOnFailure)
            },
            onCancel = { pending = null },
        )
    }
}

// ---- Demo tab ---------------------------------------------------------------------------------

@Composable
private fun ColumnScope.DemoTab(onRunDemo: () -> Unit, onStop: () -> Unit) {
    val dump by AuraRuntime.dump.collectAsState()
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(onClick = onRunDemo) { Text("Run Settings demo") }
        StopButton(onStop)
    }
    Text("Last screen dump", style = MaterialTheme.typography.titleSmall)
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        Text(
            text = dump.ifEmpty { "(nothing captured yet)" },
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
        )
    }
}

// ---- shared pieces ----------------------------------------------------------------------------

/** Pause / Resume / Skip / Retry (depending on state) plus STOP. */
@Composable
private fun RowScope.RunButtons(onStop: () -> Unit) {
    val paused by AuraRuntime.control.paused.collectAsState()
    val deciding by AuraRuntime.control.awaitingDecision.collectAsState()
    when {
        deciding -> {
            Button(onClick = { AuraRuntime.control.decide(FailureDecision.RETRY) }) { Text("Retry") }
            Button(onClick = { AuraRuntime.control.decide(FailureDecision.SKIP) }) { Text("Skip") }
        }
        paused -> {
            Button(onClick = { AuraRuntime.control.resume() }) { Text("Resume") }
            Button(onClick = { AuraRuntime.control.requestSkipNext() }) { Text("Skip next") }
        }
        else -> Button(onClick = { AuraRuntime.control.pause() }) { Text("Pause") }
    }
    StopButton(onStop)
}

@Composable
private fun PlanReviewDialog(graph: TaskGraph, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val flat = graph.flattened()
    val flagged = flat
        .filter { f -> (f.node as? ActionNode)?.let { SensitivityGuard.reason(it.step) } != null }
        .map { it.node.id }
        .toSet()
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Run \"${graph.title}\"?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (flagged.isNotEmpty()) {
                    Text("Lines with a warning sign may send, pay, delete or change data. Approve only if you intend that.\n")
                }
                flat.forEach { f ->
                    val warn = if (f.node.id in flagged) "\u26A0 " else ""
                    Text(
                        "  ".repeat(f.depth) + warn + f.node.title,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(if (flagged.isEmpty()) "Run" else "Approve & run") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } },
    )
}

/** Live task tree with tap-to-inspect. */
@Composable
private fun ColumnScope.TaskTree() {
    val graph by AuraRuntime.graph.collectAsState()
    val statuses by AuraRuntime.nodeStatuses.collectAsState()
    var inspectedId by remember { mutableStateOf<String?>(null) }

    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
        val g = graph
        if (g != null) {
            g.flattened().forEach { flat ->
                NodeRow(flat, statuses[flat.node.id] ?: NodeStatus()) { inspectedId = flat.node.id }
            }
        }
    }

    inspectedId?.let { id ->
        val node = graph?.flattened()?.firstOrNull { it.node.id == id }?.node
        val st = statuses[id] ?: NodeStatus()
        if (node != null) {
            val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
            AlertDialog(
                onDismissRequest = { inspectedId = null },
                title = { Text(node.title) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text("Type: ${node.kind()}")
                        Text("State: ${st.state}")
                        if (st.attempts > 0) Text("Attempts: ${st.attempts}")
                        if (st.iterations > 0) Text("Iteration: ${st.iteration} of ${st.iterations}")
                        if (st.detail.isNotEmpty()) Text("Detail: ${st.detail}")
                        Text("\nHistory", style = MaterialTheme.typography.titleSmall)
                        if (st.history.isEmpty()) Text("(nothing yet)", fontSize = 12.sp)
                        st.history.forEach { h ->
                            Text(
                                timeFormat.format(Date(h.atMs)) + "  " + h.text,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                            )
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { inspectedId = null }) { Text("Close") } },
            )
        }
    }
}

@Composable
private fun NodeRow(flat: FlatNode, status: NodeStatus, onClick: () -> Unit) {
    val color by animateColorAsState(nodeColor(status.state), label = "nodeColor")
    val pulse: Float = if (status.state == StepState.RUNNING) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val animated by transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
            label = "pulseAlpha",
        )
        animated
    } else {
        1f
    }
    val title = flat.node.title + if (status.iterations > 0) "   (${status.iteration}/${status.iterations})" else ""

    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = (flat.depth * 16).dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .padding(top = 4.dp)
                .size(12.dp)
                .alpha(pulse)
                .background(color, CircleShape),
        )
        Column {
            Text(title, fontSize = 14.sp)
            if (status.detail.isNotEmpty()) {
                Text(status.detail, fontSize = 12.sp, color = Color.Gray)
            }
        }
    }
}

private fun nodeColor(state: StepState): Color = when (state) {
    StepState.PENDING -> Color(0xFF9E9E9E)
    StepState.RUNNING -> Color(0xFF1E88E5)
    StepState.SUCCEEDED -> Color(0xFF2E7D32)
    StepState.WAITING -> Color(0xFFF9A825)
    StepState.FAILED -> Color(0xFFC62828)
    StepState.SKIPPED -> Color(0xFFCFD8DC)
}

@Composable
private fun StopButton(onStop: () -> Unit) {
    Button(onClick = onStop, colors = ButtonDefaults.buttonColors(containerColor = Color.Red)) { Text("STOP") }
}
