package com.sukisu.ultra.ui.component.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sukisu.ultra.Natives
import com.sukisu.ultra.R
import com.sukisu.ultra.profile.Capabilities
import com.sukisu.ultra.profile.Groups
import com.sukisu.ultra.toRawFlags
import com.sukisu.ultra.toRootProfileFlags
import com.sukisu.ultra.ui.component.material.SegmentedColumn
import com.sukisu.ultra.ui.component.material.SegmentedListItem
import com.sukisu.ultra.ui.component.material.SegmentedTextField
import com.sukisu.ultra.ui.component.miuix.AppFloatingTextField
import com.sukisu.ultra.ui.component.profile.dialogs.MultiSelectDialog
import com.sukisu.ultra.ui.component.profile.dialogs.SingleSelectDialog
import com.sukisu.ultra.ui.util.isSepolicyValid
@Composable
fun RootProfileConfigMaterial(
    modifier: Modifier = Modifier,
    fixedName: Boolean,
    enabled: Boolean = true,
    profile: Natives.Profile,
    onProfileChange: (Natives.Profile) -> Unit
) {
    Column(
        modifier = modifier.padding(bottom = 13.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)
    ) {
        if (!fixedName) {
            SegmentedColumn(
                modifier = Modifier.padding(horizontal = 16.dp),
                content = listOf {
                    SegmentedTextField(
                        value = profile.name,
                        onValueChange = { onProfileChange(profile.copy(name = it)) },
                        label = stringResource(R.string.profile_name),
                        readOnly = !enabled,
                        singleLine = true
                    )
                }
            )
        }

        UidGidPanel(
            enabled = enabled,
            uid = profile.uid,
            gid = profile.gid,
            onUidChange = { onProfileChange(profile.copy(uid = it, rootUseDefault = false)) },
            onGidChange = { onProfileChange(profile.copy(gid = it, rootUseDefault = false)) }
        )

        GroupsPanel(
            enabled = enabled,
            selected = profile.groups.mapNotNull { gid ->
                Groups.entries.find { it.gid == gid }
            },
            onSelectionChange = { selection ->
                onProfileChange(
                    profile.copy(
                        groups = selection.map { it.gid },
                        rootUseDefault = false
                    )
                )
            }
        )

        CapsPanel(
            enabled = enabled,
            selected = profile.capabilities,
            onSelectionChange = { selection ->
                onProfileChange(
                    profile.copy(
                        capabilities = selection.map { it.cap },
                        rootUseDefault = false
                    )
                )
            }
        )

        MountNameSpacePanel(
            enabled = enabled,
            namespace = profile.namespace,
            onNamespaceChange = { onProfileChange(profile.copy(namespace = it, rootUseDefault = false)) }
        )

        RootProfileFlagPanel(
            enabled = enabled,
            selected = profile.flags.toRootProfileFlags(),
            onSelectionChange = {
                onProfileChange(
                    profile.copy(
                        flags = it.toRawFlags(),
                    )
                )
            }
        )

        SELinuxPanel(
            enabled = enabled,
            context = profile.context,
            rules = profile.rules,
            onSELinuxChange = { domain, newRules ->
                // domain 和 rules 一次改完：分两次 copy 会先写出「新 domain + 旧 rules」的中间态。
                onProfileChange(
                    profile.copy(context = domain, rules = newRules, rootUseDefault = false)
                )
            }
        )
    }
}

@Composable
private fun UidGidPanel(
    enabled: Boolean,
    uid: Int,
    gid: Int,
    onUidChange: (Int) -> Unit,
    onGidChange: (Int) -> Unit
) {
    // 草稿文本留在本地：非法输入不回写 profile，避免被静默改成 0；外部值变化时按 key 复位。
    var uidText by rememberSaveable(uid) { mutableStateOf(uid.toString()) }
    var gidText by rememberSaveable(gid) { mutableStateOf(gid.toString()) }
    val uidError = uidText.isNotEmpty() && parseNonNegativeId(uidText) == null
    val gidError = gidText.isNotEmpty() && parseNonNegativeId(gidText) == null
    val idInvalidText = stringResource(R.string.profile_id_invalid)

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf(
            {
                SegmentedTextField(
                    enabled = enabled,
                    value = uidText,
                    onValueChange = { raw ->
                        uidText = raw
                        parseNonNegativeId(raw)?.let(onUidChange)
                    },
                    label = "UID",
                    singleLine = true,
                    isError = uidError,
                    supportingContent = if (uidError) { { Text(idInvalidText) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            },
            {
                SegmentedTextField(
                    enabled = enabled,
                    value = gidText,
                    onValueChange = { raw ->
                        gidText = raw
                        parseNonNegativeId(raw)?.let(onGidChange)
                    },
                    label = "GID",
                    singleLine = true,
                    isError = gidError,
                    supportingContent = if (gidError) { { Text(idInvalidText) } } else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }
        )
    )
}

@Composable
private fun GroupsPanel(
    enabled: Boolean,
    selected: List<Groups>,
    onSelectionChange: (Set<Groups>) -> Unit
) {
    val showDialog = remember { mutableStateOf(false) }

    val context = LocalContext.current

    val groups = remember {
        Groups.entries.sortedWith(
            compareBy<Groups> {
                when (it) {
                    Groups.ROOT -> 0
                    Groups.SYSTEM -> 1
                    Groups.SHELL -> 2
                    else -> Int.MAX_VALUE
                }
            }
                .then(compareBy { it.name })
        )
    }

    if (showDialog.value) {
        MultiSelectDialog(
            title = stringResource(R.string.profile_groups),
            subtitle = "${selected.size} / 32",
            items = groups,
            selectedItems = selected.toSet(),
            itemTitle = { it.display },
            itemSubtitle = { context.resources.getString(it.descRes) },
            maxSelection = 32,
            onSelectionChange = {
                onSelectionChange(it)
            },
            onDismiss = { showDialog.value = false }
        )
    }

    val noneText = stringResource(R.string.profile_none)
    val tag = if (selected.isEmpty()) {
        noneText
    } else {
        selected.joinToString(", ") { it.display }
    }

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf {
            SegmentedListItem(
                headlineContent = { Text(stringResource(R.string.profile_groups)) },
                supportingContent = { Text(tag) },
                onClick = if (enabled) {
                    { showDialog.value = true }
                } else null
            )
        }
    )
}

@Composable
private fun MountNameSpacePanel(
    enabled: Boolean,
    namespace: Int,
    onNamespaceChange: (Int) -> Unit
) {
    data class NamespaceOption(
        val value: Int,
        val label: String
    )

    val showDialog = remember { mutableStateOf(false) }

    val inheritedLabel = stringResource(R.string.profile_namespace_inherited)
    val globalLabel = stringResource(R.string.profile_namespace_global)
    val individualLabel = stringResource(R.string.profile_namespace_individual)

    val options = remember(inheritedLabel, globalLabel, individualLabel) {
        listOf(
            NamespaceOption(0, inheritedLabel),
            NamespaceOption(1, globalLabel),
            NamespaceOption(2, individualLabel)
        )
    }

    val selectedOption = options.find { it.value == namespace } ?: options[0]

    if (showDialog.value) {
        SingleSelectDialog(
            title = stringResource(R.string.profile_namespace),
            items = options,
            selectedItem = selectedOption,
            itemTitle = { it.label },
            onConfirm = {
                onNamespaceChange(it.value)
                showDialog.value = false
            },
            onDismiss = { showDialog.value = false }
        )
    }

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf {
            SegmentedListItem(
                headlineContent = { Text(stringResource(R.string.profile_namespace)) },
                supportingContent = { Text(selectedOption.label) },
                onClick = if (enabled) {
                    { showDialog.value = true }
                } else null
            )
        }
    )
}

@Composable
private fun RootProfileFlagPanel(
    enabled: Boolean,
    selected: List<Natives.Profile.RootProfileFlag>,
    onSelectionChange: (flags: List<Natives.Profile.RootProfileFlag>) -> Unit
) {
    val showDialog = remember { mutableStateOf(false) }

    val selectedFlags = remember(selected) {
        selected.mapNotNull { flag ->
            Natives.Profile.RootProfileFlag.entries.find { it.ordinal == flag.ordinal }
        }
    }

    val context = LocalContext.current

    val flags = remember {
        Natives.Profile.RootProfileFlag.entries.sortedBy { it.display }
    }

    if (showDialog.value) {
        MultiSelectDialog(
            title = stringResource(R.string.profile_flags),
            subtitle = "${selectedFlags.size} / ${Natives.Profile.RootProfileFlag.entries.size}",
            items = flags,
            selectedItems = selectedFlags.toSet(),
            itemTitle = { it.display },
            itemSubtitle = { context.resources.getString(it.desc) },
            maxSelection = Int.MAX_VALUE,
            onSelectionChange = {
                onSelectionChange(it.toList())
            },
            onDismiss = { showDialog.value = false }
        )
    }

    val noneText = stringResource(R.string.profile_none)
    val tag = if (selectedFlags.isEmpty()) {
        noneText
    } else {
        selectedFlags.joinToString(", ") { it.display }
    }

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf {
            SegmentedListItem(
                headlineContent = { Text(stringResource(R.string.profile_flags)) },
                supportingContent = { Text(tag) },
                onClick = if (enabled) {
                    { showDialog.value = true }
                } else null
            )
        }
    )
}

@Composable
private fun CapsPanel(
    enabled: Boolean,
    selected: List<Int>,
    onSelectionChange: (Set<Capabilities>) -> Unit
) {
    val showDialog = remember { mutableStateOf(false) }

    val selectedCaps = remember(selected) {
        selected.mapNotNull { cap ->
            Capabilities.entries.find { it.cap == cap }
        }
    }

    val context = LocalContext.current

    val capabilities = remember {
        Capabilities.entries.sortedBy { it.display }
    }

    if (showDialog.value) {
        MultiSelectDialog(
            title = stringResource(R.string.profile_capabilities),
            subtitle = "${selectedCaps.size} / ${Capabilities.entries.size}",
            items = capabilities,
            selectedItems = selectedCaps.toSet(),
            itemTitle = { it.display },
            itemSubtitle = { context.resources.getString(it.descRes) },
            maxSelection = Int.MAX_VALUE,
            onSelectionChange = {
                onSelectionChange(it)
            },
            onDismiss = { showDialog.value = false }
        )
    }

    val noneText = stringResource(R.string.profile_none)
    val tag = if (selectedCaps.isEmpty()) {
        noneText
    } else {
        selectedCaps.joinToString(", ") { it.display }
    }

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf {
            SegmentedListItem(
                headlineContent = { Text(stringResource(R.string.profile_capabilities)) },
                supportingContent = { Text(tag) },
                onClick = if (enabled) {
                    { showDialog.value = true }
                } else null
            )
        }
    )
}

@Composable
private fun SELinuxPanel(
    enabled: Boolean,
    context: String,
    rules: String,
    onSELinuxChange: (domain: String, rules: String) -> Unit
) {
    val showDialog = remember { mutableStateOf(false) }

    if (showDialog.value) {
        SELinuxDialog(
            domain = context,
            rules = rules,
            onConfirm = { domain, r ->
                onSELinuxChange(domain, r)
                showDialog.value = false
            },
            onDismiss = { showDialog.value = false }
        )
    }

    SegmentedColumn(
        modifier = Modifier.padding(horizontal = 16.dp),
        content = listOf {
            SegmentedListItem(
                headlineContent = { Text(stringResource(R.string.profile_selinux_context)) },
                supportingContent = { Text(context.ifEmpty { "—" }) },
                onClick = if (enabled) {
                    { showDialog.value = true }
                } else null
            )
        }
    )
}

@Composable
private fun SELinuxDialog(
    domain: String,
    rules: String,
    onConfirm: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var currentDomain by remember { mutableStateOf(domain) }
    var currentRules by remember { mutableStateOf(rules) }

    val isDomainValid = remember(currentDomain) {
        val regex = Regex("^[a-z_]+:[a-z0-9_]+:[a-z0-9_]+(:[a-z0-9_]+)?$")
        currentDomain.matches(regex)
    }
    // 校验要起一个 root shell 跑 `ksud sepolicy check`，不能在组合期同步做：
    // 每敲一个字都会卡住一帧。这里放到 IO 线程，并用 250ms 防抖合并连续输入。
    // 校验期间 `isRulesChecking` 为 true，确认按钮先禁用，避免拿旧结果放行。
    var isRulesChecking by remember { mutableStateOf(false) }
    val isRulesValid by produceState(initialValue = true, currentRules) {
        if (currentRules.isBlank()) {
            isRulesChecking = false
            value = true
            return@produceState
        }
        isRulesChecking = true
        try {
            delay(250)
            value = withContext(Dispatchers.IO) { isSepolicyValid(currentRules) }
        } finally {
            isRulesChecking = false
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.profile_selinux_context)) },
        text = {
            Column {
                AppFloatingTextField(
                    value = currentDomain,
                    onValueChange = { currentDomain = it },
                    label = stringResource(R.string.profile_selinux_domain),
                    isError = !isDomainValid,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next
                    ),
                    singleLine = true
                )
                Spacer(Modifier.height(8.dp))
                AppFloatingTextField(
                    value = currentRules,
                    onValueChange = { currentRules = it },
                    label = stringResource(R.string.profile_selinux_rules),
                    isError = !isRulesValid && !isRulesChecking,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii
                    ),
                    singleLine = false,
                    minLines = 3,
                    maxLines = 10
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(currentDomain, currentRules) },
                enabled = isDomainValid && isRulesValid && !isRulesChecking
            ) {
                Text(stringResource(R.string.confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}
