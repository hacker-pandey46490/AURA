package com.aura.core.model

/** Turns the user's own taps into task script lines. Typed text is never given to this class. */
class Recorder {
    private val lines = mutableListOf<String>()
    private var app: String? = null

    /** Call before a tap or typing. [appName] is null on the home screen. */
    fun inApp(appName: String?) {
        if (appName != null && appName != app) {
            lines += "launch $appName"
            lines += "wait 1500"
        }
        app = appName
    }

    fun tap(text: String?, desc: String?, id: String?, long: Boolean = false) {
        val t = clean(text)
        val d = clean(desc)
        // Single digits are probably a PIN pad: never record them.
        if ((t ?: d)?.let { it.length == 1 && it[0].isDigit() } == true) return
        val selector = when {
            t != null -> "text:$t"
            d != null -> "desc:$d"
            !id.isNullOrBlank() -> "id:" + id.substringAfterLast('/')
            else -> null
        }
        val verb = if (long) "longclick" else "click"
        lines += if (selector != null) "$verb $selector" else "# a tap AURA could not name"
    }

    /** A ready script line such as "swipe up" or "back". */
    fun step(line: String) {
        lines += line
    }

    fun typed() {
        if (lines.lastOrNull() != TYPED) lines += TYPED
    }

    fun script(): String = lines.joinToString("\n").ifEmpty { "# Nothing was recorded" }

    private fun clean(s: String?): String? =
        s?.substringBefore('\n')?.substringBefore("=>")?.trim()?.take(40)?.takeIf { it.isNotEmpty() }

    private companion object {
        const val TYPED = "# you typed here. To replay, write:  type = your text"
    }
}
