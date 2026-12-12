package com.aura.core.model

/**
 * Standing rules the user writes, one per line, first match wins:
 *   allow click in com.android.settings
 *   ask type matching (?i)password|otp
 *   deny * in com.*bank*
 * The word after allow/ask/deny is the step kind (click, type, swipe, launch, ...) or *.
 * Idea adapted from the user's own android-agent project.
 */
class SafetyRules private constructor(private val rules: List<Rule>) {
    enum class Verdict { ALLOW, ASK, DENY }

    class Hit(val verdict: Verdict, val source: String)

    private class Rule(val verdict: Verdict, val kind: Regex, val pkg: Regex?, val matching: Regex?, val source: String)

    /** The first rule that fits this step, or null when none does. */
    fun decide(kind: String, detail: String, packageName: String?): Hit? {
        val rule = rules.firstOrNull {
            it.kind.matches(kind) &&
                (it.pkg == null || (packageName != null && it.pkg.matches(packageName))) &&
                (it.matching == null || it.matching.containsMatchIn(detail))
        } ?: return null
        return Hit(rule.verdict, rule.source)
    }

    companion object {
        val EMPTY = SafetyRules(emptyList())

        /** Apps where every step is checked with the user, unless a rule says otherwise. */
        private val sensitiveApps = Regex(
            "(?i)(bank|paypal|wallet|\\.pay|payments|authenticator|password|keepass|bitwarden|lastpass|1password|coinbase|binance)",
        )

        fun sensitiveApp(packageName: String?): String? =
            if (packageName != null && sensitiveApps.containsMatchIn(packageName)) {
                "this is a money or security app ($packageName)"
            } else {
                null
            }

        fun parse(text: String): SafetyRules = SafetyRules(text.lines().mapNotNull(::parseLine))

        private fun parseLine(line: String): Rule? {
            val trimmed = line.substringBefore('#').trim()
            if (trimmed.isEmpty()) return null
            val words = trimmed.split(Regex("\\s+"))
            val verdict = when (words.first().lowercase()) {
                "allow" -> Verdict.ALLOW
                "ask" -> Verdict.ASK
                "deny", "block" -> Verdict.DENY
                else -> return null
            }
            val kind = words.getOrNull(1) ?: return null
            var pkg: String? = null
            var matching: Regex? = null
            var i = 2
            while (i < words.size) {
                when (words[i].lowercase()) {
                    "in" -> { pkg = words.getOrNull(i + 1); i += 2 }
                    "matching" -> {
                        matching = runCatching { Regex(words.drop(i + 1).joinToString(" ")) }.getOrNull()
                            ?: return null // a bad pattern must not silently turn a deny into nothing
                        i = words.size
                    }
                    else -> i++
                }
            }
            return Rule(verdict, glob(kind), pkg?.let(::glob), matching, trimmed)
        }

        private fun glob(p: String) =
            Regex(p.split("*").joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE)
    }
}
