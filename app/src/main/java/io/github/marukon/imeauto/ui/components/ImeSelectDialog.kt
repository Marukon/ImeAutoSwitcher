package io.github.marukon.imeauto.ui.components

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.marukon.imeauto.R
import io.github.marukon.imeauto.data.ConfigManager
import io.github.marukon.imeauto.data.model.ImeGroup
import io.github.marukon.imeauto.data.model.ImeItem

@Composable
fun ImeSelectDialog(
    title: String,
    currentSelectedId: String?,
    isImeApp: Boolean = false,
    allowDefaultOption: Boolean,
    allowFollowSystemDefault: Boolean = false,
    allowKeepCurrent: Boolean = allowDefaultOption,
    description: String? = null,
    followSystemDefaultTitle: String = "切换前的输入法",
    followSystemDefaultDescription: String = "离开专属应用后恢复原来的键盘。",
    imes: List<ImeItem>,
    groups: List<ImeGroup> = emptyList(),
    onManageGroupsClick: (() -> Unit)? = null,
    onSelectIme: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column {
                if (!description.isNullOrBlank()) {
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .heightIn(max = 380.dp)
                        .padding(vertical = 4.dp)
                ) {
                    if (allowFollowSystemDefault) {
                        item {
                            ImeChoice(
                                followSystemDefaultTitle,
                                followSystemDefaultDescription,
                                currentSelectedId.isNullOrEmpty()
                            ) { onSelectIme("") }
                        }
                    }
                    if (allowDefaultOption) {
                        item {
                            ImeChoice("使用默认规则", if (isImeApp) "输入法应用默认保留当前键盘。" else "离开专属应用后恢复回退输入法。", currentSelectedId == null) { onSelectIme(null) }
                        }
                    }
                    if (allowKeepCurrent) {
                        item {
                            ImeChoice("保持当前输入法", "即使刚离开专属应用，也保留当前键盘。", currentSelectedId == ConfigManager.RULE_KEEP_CURRENT) { onSelectIme(ConfigManager.RULE_KEEP_CURRENT) }
                        }
                    }
                    if (allowDefaultOption) {
                        if (groups.isNotEmpty() || onManageGroupsClick != null) {
                            item {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, bottom = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "应用分组 (批量管理)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (onManageGroupsClick != null) {
                                        TextButton(onClick = onManageGroupsClick) {
                                            Text(text = "管理分组", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }

                            items(groups, key = { "group_${it.id}" }) { group ->
                                val groupKey = "${ConfigManager.PREFIX_GROUP}${group.id}"
                                val targetImeName = if (group.targetImeId == ConfigManager.RULE_KEEP_CURRENT || group.targetImeId.isEmpty()) {
                                    "保持当前输入法"
                                } else {
                                    imes.firstOrNull { it.id == group.targetImeId }?.label ?: group.targetImeId
                                }

                                ImeChoice(group.name, targetImeName, currentSelectedId == groupKey) { onSelectIme(groupKey) }
                            }

                            item {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            }
                        }

                        item {
                            Text(
                                text = "单独指定输入法",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                        }
                    }

                    items(imes, key = { it.id }) { ime ->
                        ImeChoice(ime.label, ime.packageName, currentSelectedId == ime.id) { onSelectIme(ime.id) }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun ImeChoice(title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
