package io.github.marukon.imeauto.data

internal sealed interface AppRule {
    data object Default : AppRule
    data object Keep : AppRule
    data class Keyboard(val id: String) : AppRule
}

internal object RulePolicy {
    fun isKeyboard(id: String?): Boolean {
        if (id.isNullOrEmpty() || id.startsWith(ConfigManager.PREFIX_GROUP)) return false
        val slash = id.indexOf('/')
        return slash > 0 && slash < id.lastIndex
    }

    fun resolve(raw: String?, groups: Map<String, String>, isImeApp: () -> Boolean): AppRule {
        if (raw.isNullOrEmpty()) return if (isImeApp()) AppRule.Keep else AppRule.Default
        val target = if (raw.startsWith(ConfigManager.PREFIX_GROUP)) groups[raw.removePrefix(ConfigManager.PREFIX_GROUP)] else raw
        return when {
            target == ConfigManager.RULE_KEEP_CURRENT -> AppRule.Keep
            target != null && isKeyboard(target) -> AppRule.Keyboard(target)
            else -> AppRule.Default
        }
    }
}

/** One restore obligation per Android user. An unsuccessful switch cannot discharge it. */
internal class RestoreSession {
    @Volatile var needsRestore = false
        private set

    fun apply(
        rule: AppRule,
        fallback: () -> String,
        sameIme: (String, String) -> Boolean,
        fixedFallback: Boolean = false,
        currentIme: () -> String? = { null },
        switch: (String) -> Boolean
    ) {
        when (rule) {
            AppRule.Keep -> Unit
            is AppRule.Keyboard -> {
                val previous = fallback()
                if (switch(rule.id)) needsRestore = !sameIme(rule.id, previous)
            }
            AppRule.Default -> {
                if (needsRestore) {
                    val target = fallback()
                    if (RulePolicy.isKeyboard(target) && switch(target)) needsRestore = false
                } else if (fixedFallback) {
                    val target = fallback()
                    val active = currentIme()
                    if (RulePolicy.isKeyboard(target) && (active == null || !sameIme(target, active))) {
                        switch(target)
                    }
                }
            }
        }
    }
}
