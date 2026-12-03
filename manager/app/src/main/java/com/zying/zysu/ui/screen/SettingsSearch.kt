package com.zying.zysu.ui.screen

import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zying.zysu.Natives
import com.zying.zysu.R
import java.text.Normalizer
import java.util.Locale

internal enum class SettingsSearchTarget { Appearance, Display, App, Authorization, Mount, Kernel, Diagnostics, About }

private data class SettingsSearchEntry(
    val target: SettingsSearchTarget,
    val title: Int,
    val summary: Int,
    val icon: ImageVector,
    val keywords: List<Int> = emptyList(),
    val rootRequired: Boolean = false,
)

/** All query words must match; accent/case folding also works for non-Latin category names. */
internal fun settingsSearchScore(query: String, title: String, summary: String, keywords: String): Int? {
    fun fold(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    val words = fold(query).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val foldedTitle = fold(title)
    val haystack = "$foldedTitle ${fold(summary)} ${fold(keywords)}"
    if (words.isEmpty() || words.any { it !in haystack }) return null
    return words.sumOf { if (foldedTitle.startsWith(it)) 3 else if (it in foldedTitle) 2 else 1 }
}

@Composable
internal fun SettingsSearchResults(query: String, contentPadding: PaddingValues, onOpen: (SettingsSearchTarget) -> Unit) {
    val rootAvailable = remember { Natives.isManager && Natives.version != null }
    val entries = listOf(
        SettingsSearchEntry(SettingsSearchTarget.Appearance, R.string.settings_category_appearance,
            R.string.settings_category_appearance_summary, AppGlyph.Palette,
            listOf(R.string.theme_mode, R.string.app_dpi_title, R.string.settings_language,
                R.string.home_card_artwork_title, R.string.nav_style_title, R.string.nav_style_floating_drawer,
                R.string.appearance_theme_colors, R.string.appearance_background, R.string.appearance_component_opacity,
                R.string.appearance_background_overlay_opacity, R.string.appearance_typography,
                R.string.appearance_font_scale, R.string.custom_font_title)),
        SettingsSearchEntry(SettingsSearchTarget.Display, R.string.settings_category_display,
            R.string.settings_category_display_summary, AppGlyph.Display,
            listOf(R.string.settings_module_description_max_lines, R.string.show_more_module_info,
                R.string.hide_other_info, R.string.hide_seccomp_status, R.string.hide_link_card,
                R.string.hide_tag_card, R.string.appearance_home_details, R.string.hide_kernel_kernelsu_version,
                R.string.hide_zygisk_implement, R.string.hide_meta_module_implement)),
        SettingsSearchEntry(SettingsSearchTarget.App, R.string.settings_category_app,
            R.string.settings_category_app_summary, AppGlyph.SystemUpdate,
            listOf(R.string.settings_check_update, R.string.settings_auto_update_ksud, R.string.settings_uninstall)),
        SettingsSearchEntry(SettingsSearchTarget.Authorization, R.string.nav_policies,
            R.string.settings_profile_template_summary, AppGlyph.AdminPanelSettings,
            listOf(R.string.settings_profile_template, R.string.settings_superkey_management, R.string.settings_umount_modules_default), true),
        SettingsSearchEntry(SettingsSearchTarget.Mount, R.string.settings_category_mount_isolation,
            R.string.settings_category_mount_isolation_summary, AppGlyph.Layers, rootRequired = true),
        SettingsSearchEntry(SettingsSearchTarget.Kernel, R.string.settings_category_kernel,
            R.string.settings_category_kernel_summary, AppGlyph.Memory,
            listOf(R.string.selinux, R.string.settings_category_webui), true),
        SettingsSearchEntry(SettingsSearchTarget.Diagnostics, R.string.settings_category_diagnostics,
            R.string.settings_category_diagnostics_summary, AppGlyph.BugReport, listOf(R.string.send_log)),
        SettingsSearchEntry(SettingsSearchTarget.About, R.string.about, R.string.app_name, AppGlyph.Info),
    )
    val matches = entries.filter { rootAvailable || !it.rootRequired }.mapNotNull { entry ->
        val score = settingsSearchScore(query, stringResource(entry.title), stringResource(entry.summary),
            entry.keywords.map { stringResource(it) }.joinToString(" "))
        score?.let { entry to it }
    }.sortedByDescending { it.second }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(contentPadding)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppText(stringResource(R.string.settings_search_results), Modifier.padding(16.dp), style = ZysuType.heading)
        if (matches.isEmpty()) {
            AppText(stringResource(R.string.settings_search_empty), Modifier.padding(16.dp),
                style = ZysuType.body, color = CouiTheme.colorScheme.onSurfaceVariant)
        }
        matches.forEach { (entry, _) ->
            Panel {
                SettingItem(icon = entry.icon, title = stringResource(entry.title),
                    summary = stringResource(entry.summary),
                    onClick = { onOpen(entry.target) })
            }
        }
    }
}
