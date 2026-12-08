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
        if (!click && !long && !typing) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == context.packageName || pkg == keyboard || pkg == "com.android.systemui") return
        val node = event.source
        if (node?.window?.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return
        if (event.isPassword || node?.isPassword == true) return
        if (pkg == home) {
            recorder.inApp(null)
            return
        }
        recorder.inApp(appName(pkg))
        if (typing) {
            recorder.typed()
        } else if (node != null) {
            // Text inside an input field is something the user typed: do not record it.
            val text = if (node.isEditable) null else label(node)
            recorder.tap(text, node.contentDescription?.toString(), node.viewIdResourceName, long)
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
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()
}
