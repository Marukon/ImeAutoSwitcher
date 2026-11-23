package io.github.marukon.imeauto.data

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethod
import android.view.inputmethod.InputMethodManager
import io.github.marukon.imeauto.data.model.AppItem
import io.github.marukon.imeauto.data.model.ImeItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AppListLoader {

    suspend fun loadInstalledImes(context: Context): List<ImeItem> = withContext(Dispatchers.IO) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val pm = context.packageManager
        val defaultIme = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.DEFAULT_INPUT_METHOD
        ) ?: ""

        val list = imm.enabledInputMethodList.map { imi ->
            ImeItem(
                id = imi.id,
                label = imi.loadLabel(pm).toString(),
                packageName = imi.packageName,
                isDefault = imi.id == defaultIme,
                icon = imi.loadIcon(pm)
            )
        }
        list.sortedByDescending { it.isDefault }
    }

    suspend fun loadAllImePackageNames(context: Context): Set<String> = withContext(Dispatchers.IO) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val pm = context.packageManager

        val fromImm = imm.inputMethodList.map { it.packageName }.toSet()
        val fromQuery = try {
            val intent = Intent(InputMethod.SERVICE_INTERFACE)
            pm.queryIntentServices(intent, PackageManager.MATCH_ALL)
                .mapNotNull { it.serviceInfo?.packageName }
                .toSet()
        } catch (e: RuntimeException) {
            emptySet()
        }
        fromImm + fromQuery
    }

    suspend fun loadInstalledApps(
        context: Context,
        imePackages: Set<String>
    ): List<AppItem> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val installedApps = pm.getInstalledApplications(0)
        val launchablePackages = mutableSetOf<String>()
        for (category in listOf(Intent.CATEGORY_INFO, Intent.CATEGORY_LAUNCHER)) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category)
            pm.queryIntentActivities(intent, 0).mapNotNullTo(launchablePackages) {
                it.activityInfo?.packageName
            }
        }

        val result = mutableListOf<AppItem>()
        for (info in installedApps) {
            // Skip this configuration module itself
            if (info.packageName == context.packageName) continue

            val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val isLaunchable = info.packageName in launchablePackages
            val appName = info.loadLabel(pm).toString()
            val icon = info.loadIcon(pm)
            val isIme = imePackages.contains(info.packageName)

            result.add(
                AppItem(
                    name = appName,
                    packageName = info.packageName,
                    isSystem = isSystem,
                    isLaunchable = isLaunchable,
                    isImeApp = isIme,
                    icon = icon
                )
            )
        }

        val collator = java.text.Collator.getInstance(java.util.Locale.getDefault()).apply {
            strength = java.text.Collator.PRIMARY
        }

        result.sortedWith { a, b ->
            val byName = collator.compare(a.name, b.name)
            if (byName != 0) byName else a.packageName.compareTo(b.packageName)
        }
    }
}
