package com.aura.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

enum class ChatApp(val label: String, val packageName: String?) {
    CHATGPT("ChatGPT", "com.openai.chatgpt"),
    CLAUDE("Claude", "com.anthropic.claude"),
    GEMINI("Gemini", "com.google.android.apps.bard"),
    OTHER("Other app...", null),
}

/**
 * Sends [text] to a chat app through Android's normal "share text" feature.
 * If that app is not installed (or does not accept shared text) the system app chooser is shown instead.
 * Returns false only if nothing on the phone can take the text.
 */
fun shareToChatApp(context: Context, app: ChatApp, text: String): Boolean {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val target = app.packageName
    if (target != null) {
        try {
            context.startActivity(Intent(send).setPackage(target))
            return true
        } catch (e: ActivityNotFoundException) {
            // Not installed or cannot take shared text: fall back to the chooser below.
        }
    }
    return try {
        context.startActivity(Intent.createChooser(send, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }
}
