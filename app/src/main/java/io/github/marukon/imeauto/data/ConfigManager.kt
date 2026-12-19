package io.github.marukon.imeauto.data

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.provider.Settings
import android.util.Log
import io.github.libxposed.service.XposedService
import io.github.marukon.imeauto.data.model.ImeGroup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.Executors

object ConfigManager {
    const val ACTION_SYNC_CONFIG = "io.github.marukon.imeauto.ACTION_SYNC_CONFIG"
    const val EXTRA_SENDER_TOKEN = "sender_token"
    private const val PREFS_NAME = "ime_auto_config"
    const val REMOTE_PREFS_GROUP = "ime_auto_config"
    const val ACTIVE_FLAG_KEY = "io_github_marukon_imeauto_active"
    const val SETTINGS_CONFIG_KEY = "io_github_marukon_imeauto_config"
    const val SYSTEM_CONFIG_PATH = "/data/system/imeauto_config.json"

    const val RULE_KEEP_CURRENT = "__KEEP__"
    const val PREFIX_GROUP = "group:"

    const val KEY_GLOBAL_ENABLED = "global_enabled"
    const val KEY_DEFAULT_IME = "default_ime"
    const val KEY_HIDE_NO_LAUNCHER = "hide_no_launcher"
    const val KEY_AGGRESSIVE_RECHECK = "aggressive_recheck"
    const val KEY_CLIPBOARD_SYNC = "clipboard_sync"
    const val KEY_HIDE_LAUNCHER_ICON = "hide_launcher_icon"
    const val KEY_APP_RULES = "app_rules"
    const val KEY_GROUPS = "groups"
    const val KEY_KNOWN_IME_PACKAGES = "known_ime_packages"
    const val KEY_UPDATED_AT = "updated_at"

    private val configLock = Any()
    private val remoteSyncExecutor = Executors.newSingleThreadExecutor()

    @Volatile
    private var xposedService: XposedService? = null

    @Volatile
    var isFrameworkServiceConnected: Boolean = false
        set(value) {
            field = value
            frameworkConnectedFlow.value = value
        }
    val frameworkConnectedFlow = MutableStateFlow(false)
    var frameworkName: String = ""
    var frameworkVersion: String = ""

    // Volatile backing field prevents R8 from constant-folding/inlining isSelfHooked() in release builds
    @Volatile
    private var selfHookFallback = false

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    fun getPrefs(context: Context): SharedPreferences {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    enum class ModuleStatus { SYSTEM_LOADED, FRAMEWORK_ONLY, NOT_DETECTED }

    fun moduleStatus(context: Context? = null): ModuleStatus {
        if (context != null) {
            val loaded = runCatching {
                val resolver = context.contentResolver
                val boot = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1)
                boot >= 0 && Settings.Global.getString(resolver, ACTIVE_FLAG_KEY) == "boot:$boot"
            }.getOrDefault(false)
            if (loaded) return ModuleStatus.SYSTEM_LOADED
        }
        return if (isSelfHooked() || isFrameworkServiceConnected) ModuleStatus.FRAMEWORK_ONLY else ModuleStatus.NOT_DETECTED
    }

    fun isModuleActive(context: Context? = null): Boolean = moduleStatus(context) != ModuleStatus.NOT_DETECTED

    fun isSelfHooked(): Boolean {
        return selfHookFallback
    }

    fun getUpdatedAt(context: Context): Long {
        return getPrefs(context).getLong(KEY_UPDATED_AT, 0L)
    }

    private fun nextUpdatedAt(context: Context): Long {
        val current = getUpdatedAt(context)
        return maxOf(System.currentTimeMillis(), current + 1L)
    }

    fun isGlobalEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_GLOBAL_ENABLED, true)
    }

    fun setGlobalEnabled(context: Context, enabled: Boolean) = synchronized(configLock) {
        getPrefs(context).edit()
            .putBoolean(KEY_GLOBAL_ENABLED, enabled)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun getDefaultIme(context: Context): String {
        return getPrefs(context).getString(KEY_DEFAULT_IME, "") ?: ""
    }

    fun setDefaultIme(context: Context, imeId: String) = synchronized(configLock) {
        getPrefs(context).edit()
            .putString(KEY_DEFAULT_IME, imeId)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun isHideNoLauncher(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_HIDE_NO_LAUNCHER, true)
    }

    fun setHideNoLauncher(context: Context, hide: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_HIDE_NO_LAUNCHER, hide).apply()
    }

    fun isAggressiveRecheck(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_AGGRESSIVE_RECHECK, false)
    }

    fun setAggressiveRecheck(context: Context, recheck: Boolean) = synchronized(configLock) {
        getPrefs(context).edit()
            .putBoolean(KEY_AGGRESSIVE_RECHECK, recheck)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }
    fun isClipboardSync(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_CLIPBOARD_SYNC, false)
    }

    fun setClipboardSync(context: Context, clipboardSync: Boolean) = synchronized(configLock) {
        getPrefs(context).edit()
            .putBoolean(KEY_CLIPBOARD_SYNC, clipboardSync)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun isLauncherIconHidden(context: Context): Boolean {
        val pm = context.packageManager
        val aliasName = ComponentName(context, "io.github.marukon.imeauto.ui.LauncherAlias")
        return try {
            val state = pm.getComponentEnabledSetting(aliasName)
            state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } catch (t: Throwable) {
            getPrefs(context).getBoolean(KEY_HIDE_LAUNCHER_ICON, false)
        }
    }

    fun setHideLauncherIcon(context: Context, hide: Boolean) {
        val pm = context.packageManager
        val aliasName = ComponentName(context, "io.github.marukon.imeauto.ui.LauncherAlias")
        val state = if (hide) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        try {
            pm.setComponentEnabledSetting(aliasName, state, PackageManager.DONT_KILL_APP)
            getPrefs(context).edit().putBoolean(KEY_HIDE_LAUNCHER_ICON, hide).apply()
        } catch (t: Throwable) {
            Log.e("ConfigManager", "Failed to set launcher alias state: ${t.message}")
        }
    }

    fun getAppRules(context: Context): Map<String, String> {
        val rawJson = getPrefs(context).getString(KEY_APP_RULES, null) ?: return emptyMap()
        return try {
            json.decodeFromString<Map<String, String>>(rawJson)
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun setAppRule(context: Context, packageName: String, imeId: String?) = synchronized(configLock) {
        val current = getAppRules(context).toMutableMap()
        if (imeId.isNullOrEmpty()) {
            current.remove(packageName)
        } else {
            current[packageName] = imeId
        }
        val encoded = json.encodeToString(current)
        getPrefs(context).edit()
            .putString(KEY_APP_RULES, encoded)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun getGroups(context: Context): List<ImeGroup> {
        val rawJson = getPrefs(context).getString(KEY_GROUPS, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<ImeGroup>>(rawJson)
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveGroups(context: Context, groups: List<ImeGroup>) = synchronized(configLock) {
        val encoded = json.encodeToString(groups)
        getPrefs(context).edit()
            .putString(KEY_GROUPS, encoded)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun addGroup(context: Context, name: String, targetImeId: String): ImeGroup = synchronized(configLock) {
        val current = getGroups(context).toMutableList()
        val newGroup = ImeGroup(
            id = UUID.randomUUID().toString().substring(0, 8),
            name = name,
            targetImeId = targetImeId
        )
        current.add(newGroup)
        val encoded = json.encodeToString(current)
        getPrefs(context).edit()
            .putString(KEY_GROUPS, encoded)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
        newGroup
    }

    fun updateGroup(context: Context, updated: ImeGroup) = synchronized(configLock) {
        val current = getGroups(context).map {
            if (it.id == updated.id) updated else it
        }
        val encoded = json.encodeToString(current)
        getPrefs(context).edit()
            .putString(KEY_GROUPS, encoded)
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun deleteGroup(context: Context, groupId: String) = synchronized(configLock) {
        val currentGroups = getGroups(context).filter { it.id != groupId }
        val currentRules = getAppRules(context).toMutableMap()
        val targetPrefix = "$PREFIX_GROUP$groupId"
        currentRules.entries.removeIf { it.value == targetPrefix }

        getPrefs(context).edit()
            .putString(KEY_GROUPS, json.encodeToString(currentGroups))
            .putString(KEY_APP_RULES, json.encodeToString(currentRules))
            .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            .commit()
        notifyHook(context)
    }

    fun getKnownImePackages(context: Context): Set<String> {
        return getPrefs(context).getStringSet(KEY_KNOWN_IME_PACKAGES, emptySet()) ?: emptySet()
    }

    fun setKnownImePackages(context: Context, packages: Set<String>, syncNow: Boolean = true) = synchronized(configLock) {
        val current = getKnownImePackages(context).toSet()
        val changed = current != packages
        if (changed) {
            getPrefs(context).edit()
                .putStringSet(KEY_KNOWN_IME_PACKAGES, packages.toSet())
                .putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
                .commit()
            if (syncNow) {
                notifyHook(context)
            }
        }
        changed
    }

    fun buildFullConfigJson(context: Context): String = synchronized(configLock) {
        val groupsJson = json.encodeToString(getGroups(context))
        val knownImeList = getKnownImePackages(context).toList()
        val knownImeJson = json.encodeToString(knownImeList)
        var updatedAt = getUpdatedAt(context)
        if (updatedAt == 0L) {
            updatedAt = nextUpdatedAt(context)
            getPrefs(context).edit().putLong(KEY_UPDATED_AT, updatedAt).commit()
        }

        val map = mapOf(
            KEY_GLOBAL_ENABLED to isGlobalEnabled(context).toString(),
            KEY_DEFAULT_IME to getDefaultIme(context),
            KEY_AGGRESSIVE_RECHECK to isAggressiveRecheck(context).toString(),
            KEY_CLIPBOARD_SYNC to isClipboardSync(context).toString(),
            KEY_APP_RULES to (getPrefs(context).getString(KEY_APP_RULES, "{}") ?: "{}"),
            KEY_GROUPS to groupsJson,
            KEY_KNOWN_IME_PACKAGES to knownImeJson,
            KEY_UPDATED_AT to updatedAt.toString()
        )
        json.encodeToString(map)
    }

    fun exportConfigJson(context: Context): String {
        return buildFullConfigJson(context)
    }

    private val backupKeys = setOf(
        KEY_GLOBAL_ENABLED, KEY_DEFAULT_IME, KEY_AGGRESSIVE_RECHECK, KEY_CLIPBOARD_SYNC,
        KEY_APP_RULES, KEY_GROUPS, KEY_KNOWN_IME_PACKAGES
    )

    private fun parseBackupBoolean(value: String): Boolean = when {
        value.equals("true", ignoreCase = true) -> true
        value.equals("false", ignoreCase = true) -> false
        else -> throw IllegalArgumentException("Invalid boolean in backup")
    }

    fun importConfigJson(context: Context, configJson: String): Boolean = synchronized(configLock) {
        return try {
            val map = json.decodeFromString<Map<String, String>>(configJson)
            require(map.keys.any { it in backupKeys }) { "No recognized configuration fields" }
            val enabled = map[KEY_GLOBAL_ENABLED]?.let(::parseBackupBoolean) ?: true
            val recheck = map[KEY_AGGRESSIVE_RECHECK]?.let(::parseBackupBoolean) ?: false
            val clipboardSync = map[KEY_CLIPBOARD_SYNC]?.let(::parseBackupBoolean) ?: false
            val groupsList = map[KEY_GROUPS]?.let { json.decodeFromString<List<ImeGroup>>(it) }.orEmpty()
            val rulesMap = map[KEY_APP_RULES]?.let { json.decodeFromString<Map<String, String>>(it) }.orEmpty()
            val knownPackages = map[KEY_KNOWN_IME_PACKAGES]?.let { json.decodeFromString<List<String>>(it).toSet() }
            val groupIds = groupsList.map { it.id }.toSet()
            require(groupIds.size == groupsList.size && groupIds.none { it.isBlank() }) { "Invalid group IDs" }
            val cleanedRules = rulesMap.filterValues { rule ->
                if (rule.startsWith(PREFIX_GROUP)) {
                    val gId = rule.removePrefix(PREFIX_GROUP)
                    groupIds.contains(gId)
                } else {
                    true
                }
            }
            val editor = getPrefs(context).edit()
            editor.putBoolean(KEY_GLOBAL_ENABLED, enabled)
            editor.putString(KEY_DEFAULT_IME, map[KEY_DEFAULT_IME] ?: "")
            editor.putBoolean(KEY_AGGRESSIVE_RECHECK, recheck)
            editor.putBoolean(KEY_CLIPBOARD_SYNC, clipboardSync)
            editor.putString(KEY_APP_RULES, json.encodeToString(cleanedRules))
            editor.putString(KEY_GROUPS, json.encodeToString(groupsList))

            knownPackages?.let { editor.putStringSet(KEY_KNOWN_IME_PACKAGES, it) }

            editor.putLong(KEY_UPDATED_AT, nextUpdatedAt(context))
            editor.commit()
            notifyHook(context)
            true
        } catch (t: Throwable) {
            Log.e("ConfigManager", "Failed to import config JSON", t)
            false
        }
    }

    fun onXposedServiceBound(context: Context, service: XposedService) {
        xposedService = service
        val appContext = context.applicationContext ?: context
        syncToRemotePreferencesAsync(appContext)
    }

    fun onXposedServiceDied() {
        xposedService = null
    }

    private fun syncToRemotePreferencesAsync(context: Context) {
        val fullJson = buildFullConfigJson(context)
        val updatedAt = getUpdatedAt(context)
        syncToRemotePreferencesAsync(fullJson, updatedAt)
    }

    private fun syncToRemotePreferencesAsync(fullJson: String, updatedAt: Long) {
        val service = xposedService ?: return
        remoteSyncExecutor.execute {
            try {
                val remotePrefs = service.getRemotePreferences(REMOTE_PREFS_GROUP)
                val existingJson = remotePrefs.getString(SETTINGS_CONFIG_KEY, null)
                val existingUpdatedAt = remotePrefs.getLong(KEY_UPDATED_AT, 0L)
                if (existingJson == fullJson && existingUpdatedAt >= updatedAt) {
                    return@execute
                }
                remotePrefs.edit()
                    .putString(SETTINGS_CONFIG_KEY, fullJson)
                    .putLong(KEY_UPDATED_AT, updatedAt)
                    .commit()
            } catch (t: Throwable) {
                Log.w("ConfigManager", "RemotePreferences sync skipped: ${t.message}")
            }
        }
    }

    fun notifyHook(context: Context) {
        val appContext = context.applicationContext ?: context
        val fullJson: String
        val updatedAt: Long
        val globalEnabled: Boolean
        val defaultIme: String
        val aggressiveRecheck: Boolean
        val clipboardSync: Boolean
        val appRulesJson: String
        val groupsJson: String

        synchronized(configLock) {
            fullJson = buildFullConfigJson(appContext)
            updatedAt = getUpdatedAt(appContext)
            globalEnabled = isGlobalEnabled(appContext)
            defaultIme = getDefaultIme(appContext)
            aggressiveRecheck = isAggressiveRecheck(appContext)
            clipboardSync = isClipboardSync(appContext)
            appRulesJson = getPrefs(appContext).getString(KEY_APP_RULES, "{}") ?: "{}"
            groupsJson = json.encodeToString(getGroups(appContext))
        }

        // 1. Targeted system broadcast with system-signed PendingIntent sender token (system_server persists directly as UID 1000)
        try {
            val senderToken = PendingIntent.getBroadcast(
                appContext,
                0,
                Intent("io.github.marukon.imeauto.SENDER_TOKEN"),
                PendingIntent.FLAG_IMMUTABLE
            )
            val systemIntent = Intent(ACTION_SYNC_CONFIG).apply {
                setPackage("android")
                putExtra(EXTRA_SENDER_TOKEN, senderToken)
                putExtra(KEY_GLOBAL_ENABLED, globalEnabled)
                putExtra(KEY_DEFAULT_IME, defaultIme)
                putExtra(KEY_AGGRESSIVE_RECHECK, aggressiveRecheck)
                putExtra(KEY_CLIPBOARD_SYNC, clipboardSync)
                putExtra(KEY_APP_RULES, appRulesJson)
                putExtra(KEY_GROUPS, groupsJson)
                putExtra(SETTINGS_CONFIG_KEY, fullJson)
                putExtra(KEY_UPDATED_AT, updatedAt)
            }
            appContext.sendBroadcast(systemIntent)
        } catch (t: Throwable) {
            Log.w("ConfigManager", "Broadcast deferred: ${t.message}")
        }

        // 2. Direct Settings.Global write (best-effort; succeeds immediately if WRITE_SECURE_SETTINGS is granted)
        try {
            Settings.Global.putString(appContext.contentResolver, SETTINGS_CONFIG_KEY, fullJson)
        } catch (t: Throwable) {
            Log.w("ConfigManager", "Settings.Global direct write deferred: ${t.message}")
        }

        // 3. LibXposed RemotePreferences sync (persisted in LSPosed daemon without root or app background)
        syncToRemotePreferencesAsync(fullJson, updatedAt)
    }
}
