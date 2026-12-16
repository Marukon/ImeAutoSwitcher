package io.github.marukon.imeauto.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.marukon.imeauto.data.AppListLoader
import io.github.marukon.imeauto.data.AppRule
import io.github.marukon.imeauto.data.RulePolicy
import io.github.marukon.imeauto.data.ConfigManager
import io.github.marukon.imeauto.data.model.AppItem
import io.github.marukon.imeauto.data.model.ImeGroup
import io.github.marukon.imeauto.data.model.ImeItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class UsedImeFilter(
    val imeId: String,
    val label: String,
    val count: Int
)

data class GroupFilterItem(
    val groupId: String,
    val name: String,
    val count: Int
)

class MainViewModel : ViewModel() {

    private var installedApps = emptyList<AppItem>()
    private var loadJob: Job? = null
    private var initialSyncSent = false
    private var frameworkObserver: Job? = null
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed: StateFlow<Boolean> = _loadFailed

    private val _allApps = MutableStateFlow<List<AppItem>>(emptyList())
    private val _imes = MutableStateFlow<List<ImeItem>>(emptyList())
    private val _groups = MutableStateFlow<List<ImeGroup>>(emptyList())
    private val _selectedFilter = MutableStateFlow("ALL")
    private val _hideNoLauncher = MutableStateFlow(true)
    private val _hideLauncherIcon = MutableStateFlow(false)
    private val _searchQuery = MutableStateFlow("")
    private val _isLoading = MutableStateFlow(true)

    private val _globalEnabled = MutableStateFlow(true)
    val globalEnabled: StateFlow<Boolean> = _globalEnabled

    private val _defaultImeId = MutableStateFlow("")
    val defaultImeId: StateFlow<String> = _defaultImeId

    private val _passwordImeId = MutableStateFlow("")
    val passwordImeId: StateFlow<String> = _passwordImeId

    private val _aggressiveRecheck = MutableStateFlow(false)
    val aggressiveRecheck: StateFlow<Boolean> = _aggressiveRecheck
    private val _clipboardSync = MutableStateFlow(false)
    val clipboardSync: StateFlow<Boolean> = _clipboardSync

    private val _moduleStatus = MutableStateFlow(ConfigManager.ModuleStatus.NOT_DETECTED)
    val moduleStatus: StateFlow<ConfigManager.ModuleStatus> = _moduleStatus

    private val _selectedAppForImePick = MutableStateFlow<AppItem?>(null)
    val selectedAppForImePick: StateFlow<AppItem?> = _selectedAppForImePick

    private val _isPickingDefaultIme = MutableStateFlow(false)
    val isPickingDefaultIme: StateFlow<Boolean> = _isPickingDefaultIme

    val selectedFilter: StateFlow<String> = _selectedFilter
    val hideNoLauncher: StateFlow<Boolean> = _hideNoLauncher
    val hideLauncherIcon: StateFlow<Boolean> = _hideLauncherIcon
    val searchQuery: StateFlow<String> = _searchQuery
    val imes: StateFlow<List<ImeItem>> = _imes
    val groups: StateFlow<List<ImeGroup>> = _groups
    val isLoading: StateFlow<Boolean> = _isLoading

    val usedImeFilters: StateFlow<List<UsedImeFilter>> = combine(
        _allApps,
        _imes,
        _groups
    ) { apps, imes, groups ->
        val groupMap = groups.associate { it.id to it.targetImeId }
        val counts = mutableMapOf<String, Int>()

        for (app in apps) {
            val rule = app.assignedImeId ?: continue
            val effectiveIme = (RulePolicy.resolve(rule, groupMap) { app.isImeApp } as? AppRule.Keyboard)?.id
            if (!effectiveIme.isNullOrEmpty()) {
                counts[effectiveIme] = (counts[effectiveIme] ?: 0) + 1
            }
        }

        counts.map { (imeId, count) ->
            val label = imes.firstOrNull { it.id == imeId }?.label ?: imeId
            UsedImeFilter(imeId, label, count)
        }.sortedByDescending { it.count }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    val groupFilters: StateFlow<List<GroupFilterItem>> = combine(
        _allApps,
        _groups
    ) { apps, groups ->
        val counts = apps.asSequence().mapNotNull { it.assignedImeId }.groupingBy { it }.eachCount()
        groups.map { group ->
            val key = "${ConfigManager.PREFIX_GROUP}${group.id}"
            GroupFilterItem(group.id, group.name, counts[key] ?: 0)
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())


    val filteredApps: StateFlow<List<AppItem>> = combine(
        _allApps,
        _selectedFilter,
        _hideNoLauncher,
        _searchQuery,
        _groups
    ) { apps, filter, hideNoLauncher, query, groups ->
        val groupMap = groups.associate { it.id to it.targetImeId }

        apps.filter { app ->
            // Filter 1: Launcher icon availability
            val matchesLauncher = if (hideNoLauncher) app.isLaunchable else true

            // Filter 2: Filter selection (Category, Group, or specific IME)
            val matchesFilter = when {
                filter == "ALL" -> !app.isImeApp
                filter == "USER" -> !app.isSystem && !app.isImeApp
                filter == "SYSTEM" -> app.isSystem && !app.isImeApp
                filter == "IME_APPS" -> app.isImeApp
                filter == "CONFIGURED" -> app.assignedImeId != null
                filter == "GROUPED" -> app.assignedImeId?.startsWith(ConfigManager.PREFIX_GROUP) == true
                filter.startsWith("GROUP:") -> {
                    val gid = filter.removePrefix("GROUP:")
                    app.assignedImeId == "${ConfigManager.PREFIX_GROUP}$gid"
                }
                filter.startsWith("IME:") -> {
                    val targetIme = filter.removePrefix("IME:")
                    (RulePolicy.resolve(app.assignedImeId, groupMap) { app.isImeApp } as? AppRule.Keyboard)?.id == targetIme
                }
                else -> true
            }

            // Filter 3: Search query
            val matchesQuery = if (query.isBlank()) {
                true
            } else {
                app.name.contains(query, ignoreCase = true) ||
                        app.packageName.contains(query, ignoreCase = true)
            }

            matchesLauncher && matchesFilter && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun init(context: Context) {
        _globalEnabled.value = ConfigManager.isGlobalEnabled(context)
        _defaultImeId.value = ConfigManager.getDefaultIme(context)
        _passwordImeId.value = ConfigManager.getPasswordIme(context)
        _hideNoLauncher.value = ConfigManager.isHideNoLauncher(context)
        _aggressiveRecheck.value = ConfigManager.isAggressiveRecheck(context)
        _clipboardSync.value = ConfigManager.isClipboardSync(context)
        _hideLauncherIcon.value = ConfigManager.isLauncherIconHidden(context)
        _moduleStatus.value = ConfigManager.moduleStatus(context)

        val appContext = context.applicationContext ?: context
        if (frameworkObserver == null) {
            frameworkObserver = viewModelScope.launch {
                ConfigManager.frameworkConnectedFlow.collect {
                    _moduleStatus.value = ConfigManager.moduleStatus(appContext)
                }
            }
        }

        loadData(context)
    }

    fun checkModuleStatus(context: Context) {
        _moduleStatus.value = ConfigManager.moduleStatus(context)
    }

    fun loadData(context: Context) {
        if (loadJob?.isActive == true) return
        val appContext = context.applicationContext
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _loadFailed.value = false
            try {
                val imes = AppListLoader.loadInstalledImes(appContext)
                val imePackages = AppListLoader.loadAllImePackageNames(appContext)
                val apps = AppListLoader.loadInstalledApps(appContext, imePackages)

                _imes.value = imes
                _groups.value = ConfigManager.getGroups(appContext)
                _hideLauncherIcon.value = ConfigManager.isLauncherIconHidden(appContext)
                _moduleStatus.value = ConfigManager.moduleStatus(appContext)
                val packagesChanged = ConfigManager.setKnownImePackages(appContext, imePackages, syncNow = false)
                if (!initialSyncSent || packagesChanged) {
                    ConfigManager.notifyHook(appContext)
                    initialSyncSent = true
                }
                installedApps = apps
                refreshAppRules(appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: RuntimeException) {
                Log.w("MainViewModel", "Unable to refresh installed apps and input methods", e)
                _loadFailed.value = true
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun setGlobalEnabled(context: Context, enabled: Boolean) {
        _globalEnabled.value = enabled
        ConfigManager.setGlobalEnabled(context, enabled)
    }

    fun setDefaultIme(context: Context, imeId: String) {
        _defaultImeId.value = imeId
        ConfigManager.setDefaultIme(context, imeId)
    }

    fun setPasswordIme(context: Context, imeId: String) {
        _passwordImeId.value = imeId
        ConfigManager.setPasswordIme(context, imeId)
    }

    fun setHideNoLauncher(context: Context, hide: Boolean) {
        _hideNoLauncher.value = hide
        ConfigManager.setHideNoLauncher(context, hide)
    }

    fun setAggressiveRecheck(context: Context, enabled: Boolean) {
        _aggressiveRecheck.value = enabled
        ConfigManager.setAggressiveRecheck(context, enabled)
    }
    fun setClipboardSync(context: Context, enabled: Boolean) {
        _clipboardSync.value = enabled
        ConfigManager.setClipboardSync(context, enabled)
    }

    fun setHideLauncherIcon(context: Context, hide: Boolean): Boolean {
        ConfigManager.setHideLauncherIcon(context, hide)
        _hideLauncherIcon.value = ConfigManager.isLauncherIconHidden(context)
        return _hideLauncherIcon.value == hide
    }

    fun setSelectedFilter(filter: String) {
        _selectedFilter.value = filter
    }

    private fun validateSelectedFilter() {
        val cur = _selectedFilter.value
        if (cur.startsWith("GROUP:")) {
            val gid = cur.removePrefix("GROUP:")
            if (_groups.value.none { it.id == gid }) {
                _selectedFilter.value = "ALL"
            }
        } else if (cur.startsWith("IME:")) {
            val targetIme = cur.removePrefix("IME:")
            val groupMap = _groups.value.associate { it.id to it.targetImeId }
            val stillUsed = _allApps.value.any { app ->
                val rule = app.assignedImeId ?: return@any false
                if (rule == targetIme) true
                else if (rule.startsWith(ConfigManager.PREFIX_GROUP)) {
                    groupMap[rule.removePrefix(ConfigManager.PREFIX_GROUP)] == targetIme
                } else false
            }
            if (!stillUsed) {
                _selectedFilter.value = "ALL"
            }
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectAppForImePick(app: AppItem?) {
        _selectedAppForImePick.value = app
    }

    fun setPickingDefaultIme(picking: Boolean) {
        _isPickingDefaultIme.value = picking
    }

    private fun refreshAppRules(context: Context) {
        val rules = ConfigManager.getAppRules(context)
        val (configured, others) = installedApps.map { app ->
            val rule = rules[app.packageName]
            if (rule == null) app else app.copy(assignedImeId = rule)
        }.partition { it.assignedImeId != null }
        _allApps.value = configured + others
        _selectedAppForImePick.value?.let { selected ->
            _selectedAppForImePick.value = _allApps.value.firstOrNull { it.packageName == selected.packageName }
        }
        validateSelectedFilter()
    }

    fun updateAppIme(context: Context, packageName: String, imeId: String?) {
        ConfigManager.setAppRule(context, packageName, imeId)
        refreshAppRules(context)
        _selectedAppForImePick.value = null
    }

    fun addGroup(context: Context, name: String, targetImeId: String) {
        ConfigManager.addGroup(context, name, targetImeId)
        _groups.value = ConfigManager.getGroups(context)
    }

    fun updateGroup(context: Context, group: ImeGroup) {
        ConfigManager.updateGroup(context, group)
        _groups.value = ConfigManager.getGroups(context)
        refreshAppRules(context)
    }

    fun deleteGroup(context: Context, groupId: String) {
        if (_selectedFilter.value == "GROUP:$groupId") {
            setSelectedFilter("ALL")
        }
        ConfigManager.deleteGroup(context, groupId)
        _groups.value = ConfigManager.getGroups(context)
        refreshAppRules(context)
    }

    fun exportConfig(context: Context): String {
        return ConfigManager.exportConfigJson(context)
    }

    fun importConfig(context: Context, jsonStr: String): Boolean {
        val success = ConfigManager.importConfigJson(context, jsonStr)
        if (success) {
            init(context)
        }
        return success
    }
}
