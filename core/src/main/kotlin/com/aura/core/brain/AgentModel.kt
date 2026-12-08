package com.aura.core.brain

import com.aura.core.model.ScreenSnapshot
import com.aura.core.model.TaskScriptParser
import com.aura.core.model.TaskStep
import com.aura.core.model.UiNode
import com.aura.core.model.flatten

/** What the AI decided to do next while it watches the screen. */
sealed interface AgentDecision {
    data class Act(val line: String, val step: TaskStep) : AgentDecision
    data class Done(val summary: String) : AgentDecision
    data class Ask(val question: String) : AgentDecision
    data class Fail(val reason: String) : AgentDecision
    data class Invalid(val problem: String) : AgentDecision
}

/** Parses one AI reply: ACT: <one script step> | DONE: <summary> | ASK: <question> | FAIL: <reason>. */
object AgentReplyParser {
    private val prefixes = listOf("ACT:", "DONE:", "ASK:", "FAIL:")

    fun parse(reply: String): AgentDecision {
        val lines = PlannerSession.cleanReply(reply).lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return AgentDecision.Invalid("the reply was empty")
        val line = lines.firstOrNull { l -> prefixes.any { l.startsWith(it, ignoreCase = true) } }
            ?: return AgentDecision.Invalid("the reply did not start with ACT:, DONE:, ASK: or FAIL:")
        val prefix = prefixes.first { line.startsWith(it, ignoreCase = true) }
        val body = line.substring(prefix.length).trim()
        return when (prefix) {
            "ACT:" -> try {
                AgentDecision.Act(body, TaskScriptParser.parseStepLine(body))
            } catch (e: IllegalArgumentException) {
                AgentDecision.Invalid("step \"$body\" is not valid: ${e.message}")
            }
            "DONE:" -> AgentDecision.Done(body.ifEmpty { "Done" })
            "ASK:" -> if (body.isEmpty()) AgentDecision.Invalid("the question was empty") else AgentDecision.Ask(body)
            else -> AgentDecision.Fail(body.ifEmpty { "The AI gave up" })
        }
    }
}

/**
 * Compact text view of the screen that is sent to the AI in agent mode.
 * Privacy: password fields are already redacted by the observer; text typed into any input field is
 * never included (only "has text"), and the output is capped in size.
 */
object ScreenView {
    private const val MAX_TEXT = 80

    fun render(snapshot: ScreenSnapshot?, maxChars: Int = 3500): String {
        if (snapshot == null) return "(the screen could not be read - it may be a protected screen)"
        val sb = StringBuilder("app: ").append(snapshot.packageName).append('\n')
        val seen = HashSet<String>()
        var truncated = false
        for (node in snapshot.root.flatten()) {
            val line = describe(node) ?: continue
            if (!seen.add(line)) continue
            if (sb.length + line.length + 1 > maxChars) {
                truncated = true
                break
            }
            sb.append(line).append('\n')
        }
        if (truncated) sb.append("... more elements not shown (scroll to see more)\n")
        return sb.toString()
    }

    private fun describe(node: UiNode): String? {
        val text = node.text?.trim().orEmpty()
        val desc = node.contentDescription?.trim().orEmpty()
        val interactive = node.clickable || node.editable || node.scrollable
        if (text.isEmpty() && desc.isEmpty() && !interactive) return null
        val sb = StringBuilder("- ")
        if (node.editable) {
            sb.append("[input]")
            if (text.isNotEmpty()) sb.append(" (has text)")
        } else if (text.isNotEmpty()) {
            sb.append('"').append(text.take(MAX_TEXT).replace('\n', ' ')).append('"')
        }
        if (desc.isNotEmpty()) sb.append(" desc=\"").append(desc.take(MAX_TEXT).replace('\n', ' ')).append('"')
        node.viewId?.takeIf { it.isNotEmpty() }?.let { sb.append(" id=").append(it.substringAfterLast('/')) }
        val flags = buildList {
            if (node.clickable) add("click")
            if (node.scrollable) add("scroll")
            if (!node.enabled) add("disabled")
        }
        if (flags.isNotEmpty()) sb.append(" [").append(flags.joinToString(",")).append(']')
        return sb.toString()
    }
}

object AgentPrompt {
    private val base = """
You are the agent of AURA, an app that operates an Android phone through its accessibility service.
You work in a loop: you are shown the CURRENT SCREEN and the progress so far, and you reply with exactly ONE next step. After each step you see the new screen.

REPLY FORMAT: exactly one line, no explanation, no markdown:
ACT: <one step>      do the next step
DONE: <short summary>  the goal is finished and you can see it on screen
ASK: <short question>  you need information from the user, or several options fit and you cannot tell which one the user wants
FAIL: <short reason>   the goal cannot be done

STEPS (one per ACT)
launch <app name> | wait <milliseconds, 800-2000> | click <selector> | longclick <selector> | doubletap <selector>
type <selector> = <text>   or: type = <text> for the focused field
enter | scroll forward | scroll backward | swipe up|down|left|right | back | home
Selectors: text:<visible text>, desc:<content description>, id:<view id>. Copy the text, desc or id exactly from the screen list. Prefer text:, then desc:, then id:.
You may add "=> changed", "=> text:<text>" or "=> pkg:<package>" after a step to check its result.

RULES
- Use only what is on the screen list. If the target is not visible, scroll or go back; do not guess names.
- After launching an app, wait before the next step.
- Popups, permission dialogs, cookie banners, ads and "rate us" boxes: dismiss them with the safest option (Not now, Skip, Close, Deny). Never accept purchases, subscriptions or installs unless the goal says so.
- Never invent personal details (names, numbers, addresses, messages). If a detail is missing, ASK.
- Never type or read out passwords, PINs, one-time codes or card numbers. If the goal needs one, FAIL and tell the user to do that part themselves.
- Do not send, pay, delete, buy or post unless the goal explicitly asks for it. AURA will ask the user to approve such steps.
- If the same step does not work twice, try another way. If you are stuck, ASK or FAIL; do not repeat yourself.
- Say DONE only when the result is visible on screen.
""".trim()

    fun system(appNames: List<String>): String =
        if (appNames.isEmpty()) base else base + "\n\nINSTALLED APPS (use these exact names with launch):\n" + appNames.joinToString(", ")
}
