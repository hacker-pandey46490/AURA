package com.aura.automation

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.aura.core.model.Recorder

/** Reads tap events while recording. Never reads what is typed; skips keyboards and password fields. */
internal class TapRecorder(private val context: Context) {
    private val recorder = Recorder()
    private val keyboard = Settings.Secure
        .getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
    private val home = context.packageManager
        .resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName

    fun onEvent(event: AccessibilityEvent) {
        val type = event.eventType
        val click = type == AccessibilityEvent.TYPE_VIEW_CLICKED
        val long = type == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED
        val typing = type == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
        val opened = type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!click && !long && !typing && !opened) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == context.packageName || pkg == keyboard || pkg == "com.android.systemui") return
        val node = event.source
        if (node?.window?.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return
        if (event.isPassword || node?.isPassword == true) return
        if (pkg == home) {
            recorder.inApp(null)
            return
        }
        // Opening an app counts, even if nothing is tapped inside it. System popups have no name here.
        appName(pkg)?.let { recorder.inApp(it) }
        if (opened) return
        if (typing) {
            recorder.typed()
        } else {
            // Text inside an input field is something the user typed: do not record it.
            val input = node?.isEditable == true || event.className?.contains("EditText") == true
            // Some apps give no node (or an unnamed one): fall back to what the event itself says.
            val text = if (input) null else node?.let { label(it) } ?: event.text.firstOrNull()?.toString()
            val desc = node?.contentDescription ?: event.contentDescription
            recorder.tap(text, desc?.toString(), node?.viewIdResourceName, long)
        }
    }

    fun script(): String = recorder.script()

    private fun label(node: AccessibilityNodeInfo, depth: Int = 0): String? {
        if (node.isEditable || node.isPassword) return null
        node.text?.toString()?.takeIf { it.isNotBlank() }?.let { return it }
        if (depth >= 4) return null
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { child -> label(child, depth + 1)?.let { return it } }
        }
        return null
    }

    private fun appName(pkg: String): String? = runCatching {
        val pm = context.packageManager
        if (pm.getLaunchIntentForPackage(pkg) == null) return null
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()
}
