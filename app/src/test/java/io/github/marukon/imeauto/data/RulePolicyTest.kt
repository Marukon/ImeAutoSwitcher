package io.github.marukon.imeauto.data

import android.text.InputType
import org.junit.Assert.*
import org.junit.Test

class RulePolicyTest {
    private val home = "board/.Home"
    private val work = "board/.Work"
    private val groups = mapOf("work" to work, "keep" to ConfigManager.RULE_KEEP_CURRENT)
    private val session = RestoreSession()
    private val attempts = mutableListOf<String>()

    private fun enter(rule: AppRule, success: Boolean = true) {
        session.apply(rule, { home }, { a, b -> a == b }) { attempts += it; success }
    }

    @Test fun defaultDependsOnTheAppType() {
        assertEquals(AppRule.Default, RulePolicy.resolve(null, groups) { false })
        assertEquals(AppRule.Keep, RulePolicy.resolve(null, groups) { true })
    }

    @Test fun explicitTargetsTakePriorityOverAppType() {
        for (isIme in listOf(false, true)) {
            assertEquals(AppRule.Keep, RulePolicy.resolve(ConfigManager.RULE_KEEP_CURRENT, groups) { isIme })
            assertEquals(AppRule.Keyboard(work), RulePolicy.resolve(work, groups) { isIme })
            assertEquals(AppRule.Keyboard(work), RulePolicy.resolve("group:work", groups) { isIme })
            assertEquals(AppRule.Keep, RulePolicy.resolve("group:keep", groups) { isIme })
            assertEquals(AppRule.Default, RulePolicy.resolve("group:missing", groups) { isIme })
        }
    }

    @Test fun passwordInputUsesTheDedicatedImeAndOtherFieldsKeepAppRules() {
        assertEquals(
            AppRule.Keyboard("secure/.Ime"),
            RulePolicy.resolveForInput(work, groups, "secure/.Ime", true) { false }
        )
        assertEquals(
            AppRule.Keyboard(work),
            RulePolicy.resolveForInput(work, groups, "secure/.Ime", false) { false }
        )
        assertEquals(
            AppRule.Keyboard(work),
            RulePolicy.resolveForInput(work, groups, "", true) { false }
        )
    }

    @Test fun leavingPasswordInputReturnsToTheAppSpecificIme() {
        val passwordSession = RestoreSession()
        val switches = mutableListOf<String>()
        val passwordRule = RulePolicy.resolveForInput(work, groups, "secure/.Ime", true) { false }
        val appRule = RulePolicy.resolveForInput(work, groups, "secure/.Ime", false) { false }
        val applyRule: (AppRule) -> Unit = { rule ->
            passwordSession.apply(
                rule,
                fallback = { home },
                sameIme = { a, b -> a == b }
            ) { target ->
                switches += target
                true
            }
        }

        applyRule(passwordRule)
        applyRule(appRule)

        assertEquals(listOf("secure/.Ime", work), switches)
    }

    @Test fun detectsTextAndNumericPasswordVariationsOnly() {
        assertTrue(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD))
        assertTrue(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD))
        assertTrue(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD))
        assertTrue(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD))
        assertFalse(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS))
        assertFalse(RulePolicy.isPasswordInput(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL))
    }

    @Test fun ordinaryAppsDoNotForceTheDefaultOutsideACustomSession() {
        enter(AppRule.Default)
        enter(AppRule.Keyboard(home))
        enter(AppRule.Default)
        assertEquals(listOf(home), attempts)
    }

    @Test fun keepCurrentDefersRestoreUntilAnOrdinaryApp() {
        enter(AppRule.Keyboard(work)); enter(AppRule.Keep); enter(AppRule.Default); enter(AppRule.Default)
        assertEquals(listOf(work, home), attempts)
        assertFalse(session.needsRestore)
    }

    @Test fun failedReplacementAndFailedRestorePreserveTheObligation() {
        enter(AppRule.Keyboard(work)); enter(AppRule.Keyboard("gone/.Ime"), false)
        enter(AppRule.Default, false)
        assertTrue(session.needsRestore)
        enter(AppRule.Default)
        assertEquals(listOf(work, "gone/.Ime", home, home), attempts)
        assertFalse(session.needsRestore)
    }

    @Test fun failedFirstSwitchDoesNotCreateAnObligation() {
        enter(AppRule.Keyboard(work), false); enter(AppRule.Default)
        assertEquals(listOf(work), attempts)
    }

    @Test fun fixedFallbackRestoresDriftedSystemImeInOrdinaryApps() {
        var active = "board/.Other"
        session.apply(
            AppRule.Default,
            fallback = { home },
            sameIme = { a, b -> a == b },
            fixedFallback = true,
            currentIme = { active }
        ) { target ->
            attempts += target
            active = target
            true
        }
        session.apply(
            AppRule.Default,
            fallback = { home },
            sameIme = { a, b -> a == b },
            fixedFallback = true,
            currentIme = { active }
        ) { target ->
            attempts += target
            true
        }
        assertEquals(listOf(home), attempts)
    }
}
