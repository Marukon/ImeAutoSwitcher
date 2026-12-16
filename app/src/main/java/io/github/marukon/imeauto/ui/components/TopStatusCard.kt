package io.github.marukon.imeauto.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.marukon.imeauto.data.ConfigManager.ModuleStatus

@Composable
fun TopStatusCard(
    moduleStatus: ModuleStatus,
    globalEnabled: Boolean,
    onGlobalEnabledChange: (Boolean) -> Unit,
    defaultImeLabel: String,
    onDefaultImeClick: () -> Unit,
    passwordImeLabel: String,
    onPasswordImeClick: () -> Unit,
    groupCount: Int,
    onOpenGroupManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(shape = RoundedCornerShape(20.dp), color = scheme.primaryContainer, contentColor = scheme.onPrimaryContainer) {
            Row(
                Modifier.fillMaxWidth().toggleable(value = globalEnabled, role = Role.Switch, onValueChange = onGlobalEnabledChange)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("自动切换", style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            !globalEnabled -> "已暂停 · 已保存的规则会保留"
                            moduleStatus == ModuleStatus.SYSTEM_LOADED -> "系统框架已加载"
                            moduleStatus == ModuleStatus.FRAMEWORK_ONLY -> "已连接 LSPosed，待确认系统框架作用域"
                            else -> "待激活 · 在 LSPosed 勾选系统框架并重启"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                Spacer(Modifier.width(12.dp))
                Switch(checked = globalEnabled, onCheckedChange = null)
            }
        }
        Surface(shape = RoundedCornerShape(16.dp), color = scheme.surfaceContainerLow) {
            Column {
                SettingsEntry(Icons.Default.Keyboard, "回退输入法", defaultImeLabel, onDefaultImeClick)
                HorizontalDivider(Modifier.padding(start = 54.dp, end = 16.dp), color = scheme.outlineVariant)
                SettingsEntry(Icons.Default.Keyboard, "密码输入法", passwordImeLabel, onPasswordImeClick)
                HorizontalDivider(Modifier.padding(start = 54.dp, end = 16.dp), color = scheme.outlineVariant)
                SettingsEntry(Icons.Default.Folder, "应用分组", if (groupCount == 0) "创建分组" else "$groupCount 个分组", onOpenGroupManager)
            }
        }
    }
}

@Composable
private fun SettingsEntry(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 54.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Default.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
