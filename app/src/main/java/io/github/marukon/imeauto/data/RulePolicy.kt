package io.github.marukon.imeauto.data

import android.text.InputType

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

    fun resolveForInput(
        raw: String?,
        groups: Map<String, String>,
        passwordImeId: String?,
        isPasswordInput: Boolean,
        isImeApp: () -> Boolean
    ): AppRule {
        passwordImeId?.takeIf { isPasswordInput && isKeyboard(it) }?.let {
            return AppRule.Keyboard(it)
        }
        return resolve(raw, groups, isImeApp)
    }

    fun isPasswordInput(inputType: Int): Boolean {
        val inputClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputClass) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER -> variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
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
