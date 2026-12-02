package com.zying.zysu.ui.component.profile

import androidx.compose.foundation.layout.Column
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.clickHapticFeedback
import com.zying.zysu.ui.util.listAppProfileTemplates
import com.zying.zysu.ui.util.setSepolicy
import com.zying.zysu.ui.viewmodel.getTemplateInfoById

/**
 * @author weishu
 * @date 2023/10/21.
 */
@Composable
fun TemplateConfig(
    profile: Natives.Profile,
    onViewTemplate: (id: String) -> Unit = {},
    onManageTemplate: () -> Unit = {},
    onProfileChange: (Natives.Profile) -> Unit
) {
    val templates = listAppProfileTemplates()
    val selected = profile.rootTemplate
    Column {
        ChoiceField(
            title = stringResource(R.string.profile_template),
            options = templates.map { it to it },
            selected = selected,
        ) { id ->
            val info = getTemplateInfoById(id) ?: return@ChoiceField
            if (setSepolicy(id, info.rules.joinToString("\n"))) {
                onProfileChange(profile.copy(rootTemplate = id, rootUseDefault = false, uid = info.uid,
                    gid = info.gid, groups = info.groups, capabilities = info.capabilities,
                    context = info.context, namespace = info.namespace))
            }
        }
        if (templates.isEmpty()) {
            ActionButton(onClick = onManageTemplate, variant = ActionVariant.Tonal) {
                AppText(stringResource(R.string.app_profile_template_create))
            }
        } else {
            // Keep templates available for inspection before applying one to an app.
            ChoiceField(title = stringResource(R.string.app_profile_template_view),
                options = templates.map { it to it }, selected = null, onSelect = onViewTemplate)
        }
    }
}
