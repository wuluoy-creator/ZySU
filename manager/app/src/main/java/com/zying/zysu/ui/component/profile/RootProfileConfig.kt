package com.zying.zysu.ui.component.profile

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.selection.toggleable
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.text.isDigitsOnly
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.profile.Capabilities
import com.zying.zysu.profile.Groups
import com.zying.zysu.ui.component.rememberCustomDialog
import com.zying.zysu.ui.component.performClickHapticFeedback
import com.zying.zysu.ui.util.isSepolicyValid

@Composable
fun RootProfileConfig(
    modifier: Modifier = Modifier,
    fixedName: Boolean,
    profile: Natives.Profile,
    onProfileChange: (Natives.Profile) -> Unit,
) {
    Column(modifier = modifier) {
        if (!fixedName) {
            FormField(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                label = { AppText(stringResource(R.string.profile_name)) },
                value = profile.name,
                onValueChange = { onProfileChange(profile.copy(name = it)) },
            )
        }



        UidPanel(uid = profile.uid, label = "uid", onUidChange = {
            onProfileChange(
                profile.copy(
                    uid = it,
                    rootUseDefault = false
                )
            )
        })

        UidPanel(uid = profile.gid, label = "gid", onUidChange = {
            onProfileChange(
                profile.copy(
                    gid = it,
                    rootUseDefault = false
                )
            )
        })

        val selectedGroups = profile.groups.ifEmpty { listOf(0) }.let { e ->
            e.mapNotNull { g ->
                Groups.entries.find { it.gid == g }
            }
        }
        GroupsPanel(selectedGroups) {
            onProfileChange(
                profile.copy(
                    groups = it.map { group -> group.gid }.ifEmpty { listOf(0) },
                    rootUseDefault = false
                )
            )
        }

        val selectedCaps = profile.capabilities.mapNotNull { e ->
            Capabilities.entries.find { it.cap == e }
        }

        CapsPanel(selectedCaps) {
            onProfileChange(
                profile.copy(
                    capabilities = it.map { cap -> cap.cap },
                    rootUseDefault = false
                )
            )
        }

        SELinuxPanel(profile = profile, onSELinuxChange = { domain, rules ->
            onProfileChange(
                profile.copy(
                    context = domain,
                    rules = rules,
                    rootUseDefault = false
                )
            )
        })

        // When the profile still uses the default, seed the toggle from the
        // global "防逃逸" default; once customized, reflect the profile's flag.
        val noNewPrivs = if (profile.rootUseDefault) {
            Natives.isDefaultNoNewPrivsEnabled()
        } else {
            profile.flags and Natives.FLAG_KSU_NO_NEW_PRIVS != 0L
        }
        ToggleRow(
            title = stringResource(R.string.profile_no_new_privs),
            summary = stringResource(R.string.profile_no_new_privs_summary),
            checked = noNewPrivs,
            onCheckedChange = { checked ->
                val newFlags = if (checked) {
                    profile.flags or Natives.FLAG_KSU_NO_NEW_PRIVS
                } else {
                    profile.flags and Natives.FLAG_KSU_NO_NEW_PRIVS.inv()
                }
                onProfileChange(
                    profile.copy(flags = newFlags, rootUseDefault = false)
                )
            },
        )

    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GroupsPanel(selected: List<Groups>, closeSelection: (selection: Set<Groups>) -> Unit) {
    val groups = remember(selected) {
        Groups.entries.sortedWith(compareBy<Groups> { it !in selected }.thenBy {
            when (it) {
                Groups.ROOT -> 0
                Groups.SYSTEM -> 1
                Groups.SHELL -> 2
                else -> 3
            }
        }.thenBy { it.name })
    }
    ProfileChecklist(stringResource(R.string.profile_groups), groups, selected.toSet(),
        name = { it.display }, description = { it.desc }, limit = 32, onApply = closeSelection)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CapsPanel(
    selected: Collection<Capabilities>,
    closeSelection: (selection: Set<Capabilities>) -> Unit
) {
    val caps = remember(selected) { Capabilities.entries.sortedWith(compareBy<Capabilities> { it !in selected }.thenBy { it.name }) }
    ProfileChecklist(stringResource(R.string.profile_capabilities), caps, selected.toSet(),
        name = { it.display }, description = { it.desc }, limit = caps.size, onApply = closeSelection)
}

/** The panel is the action; its value pills never intercept taps or add empty actions. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileSelectionPanel(title: String, values: List<String>, onClick: () -> Unit) {
    Panel(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            .clip(CouiPageDefaults.shape)
            .clickable(role = Role.Button, onClickLabel = title, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(title, Modifier.weight(1f), style = ZysuType.heading)
                Glyph(
                    AppGlyph.Edit,
                    null,
                    tint = CouiTheme.colorScheme.accent,
                )
            }
            if (values.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    values.forEach { value ->
                        SurfaceBox(
                            shape = RoundedCornerShape(percent = 50),
                            color = ZysuColors.accentWash.copy(alpha = 0.65f),
                            contentColor = CouiTheme.colorScheme.onSurface,
                        ) {
                            AppText(
                                value,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = ZysuType.heading,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UidPanel(uid: Int, label: String, onUidChange: (Int) -> Unit) {

    DetailRow(
        headlineContent = {
        var isError by remember {
            mutableStateOf(false)
        }
        var lastValidUid by remember {
            mutableIntStateOf(uid)
        }
        val keyboardController = LocalSoftwareKeyboardController.current

        FormField(
            modifier = Modifier.fillMaxWidth(),
            label = { AppText(label) },
            value = uid.toString(),
            isError = isError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(onDone = {
                keyboardController?.hide()
            }),
            onValueChange = {
                if (it.isEmpty()) {
                    onUidChange(0)
                    return@FormField
                }
                val valid = isTextValidUid(it)

                val targetUid = if (valid) it.toInt() else lastValidUid
                if (valid) {
                    lastValidUid = it.toInt()
                }

                onUidChange(targetUid)

                isError = !valid
            },
        )
    },
    )
}

@Composable
private fun SELinuxPanel(
    profile: Natives.Profile,
    onSELinuxChange: (domain: String, rules: String) -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var domain by remember { mutableStateOf(profile.context) }
    var rules by remember { mutableStateOf(profile.rules) }
    val domainValid = domain.matches(Regex("^[a-z_]+:[a-z0-9_]+:[a-z0-9_]+(:[a-z0-9_]+)?$"))
    val rulesValid = remember(rules) { rules.isBlank() || isSepolicyValid(rules) }
    ManagerDialog(
        visible = open, title = stringResource(R.string.profile_selinux_context), onDismissRequest = { open = false },
        primary = CouiDialogAction(stringResource(android.R.string.ok), { open = false; onSELinuxChange(domain, rules) }, enabled = domainValid && rulesValid),
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), { open = false }),
    ) {
        Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            FormField(domain, { domain = it }, label = { AppText(stringResource(R.string.profile_selinux_domain)) },
                isError = !domainValid, singleLine = true,
                supportingText = if (!domainValid) ({ AppText("user:role:type:level") }) else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next))
            FormField(rules, { rules = it }, label = { AppText(stringResource(R.string.profile_selinux_rules)) },
                isError = !rulesValid, minLines = 3, maxLines = 10, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii))
        }
    }

    SurfaceBox(
        onClick = { domain = profile.context; rules = profile.rules; open = true },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = CouiShape(20.dp),
        color = CouiTheme.colorScheme.container.copy(alpha = 0.35f),
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.heightIn(min = 64.dp).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppText(
                    stringResource(R.string.profile_selinux_context),
                    style = ZysuType.caption,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
                AppText(profile.context, style = ZysuType.body)
            }
            Glyph(
                AppGlyph.Edit,
                null,
                tint = CouiTheme.colorScheme.accent,
            )
        }
    }
}


private fun isTextValidUid(text: String): Boolean {
    return text.isNotEmpty() && text.isDigitsOnly() && text.toIntOrNull()?.let { it >= 0 } == true
}

@Composable
private fun <T> ProfileChecklist(
    title: String,
    options: List<T>,
    selected: Set<T>,
    name: (T) -> String,
    description: (T) -> String,
    limit: Int,
    onApply: (Set<T>) -> Unit,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var draft by remember { mutableStateOf(selected) }
    ProfileSelectionPanel(title, selected.map(name)) { draft = selected; open = true }
    ManagerDialog(
        visible = open, title = title, onDismissRequest = { open = false },
        primary = CouiDialogAction(stringResource(android.R.string.ok), { open = false; onApply(draft) }),
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), { open = false }),
    ) {
        options.forEachIndexed { index, option ->
            if (index > 0) Divider()
            val marked = option in draft
            val selectable = marked || draft.size < limit
            Item(
                modifier = Modifier.toggleable(marked, enabled = selectable, role = Role.Checkbox, onValueChange = { value ->
                    draft = if (value) draft + option else draft - option
                }),
                title = { AppText(name(option), style = ZysuType.heading) },
                summary = { AppText(description(option), style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant) },
                trailing = { CheckControl(marked, onCheckedChange = null, enabled = selectable) },
            )
        }
    }
}
