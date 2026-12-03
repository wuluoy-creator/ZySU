package ui.screen.moreSettings

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.itos.coui.dialog.CouiDialogAction
import com.itos.coui.dialog.CouiDialogActionStyle
import com.itos.coui.dialog.CouiSingleChoiceItem
import com.itos.coui.dialog.SingleChoiceDialog
import com.itos.coui.icons.CouiIcons
import com.itos.coui.layout.Divider
import com.itos.coui.layout.Item
import com.itos.coui.slider.Slider
import com.itos.coui.theme.CouiTheme
import com.topjohnwu.superuser.ShellUtils
import com.zying.zysu.BuildConfig
import com.zying.zysu.R
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.component.compat.NavigationBarStyle
import com.zying.zysu.ui.component.compat.NavigationBarStylePreferences
import com.zying.zysu.ui.component.compat.rememberNavigationBarStyle
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.theme.ThemeMode
import com.zying.zysu.ui.theme.ThemePreference
import com.zying.zysu.ui.theme.ZysuType
import com.zying.zysu.ui.util.isSELinuxEnforcing
import com.zying.zysu.ui.util.withRootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ui.screen.moreSettings.component.AppBackgroundSetting
import ui.screen.moreSettings.component.FontAppearanceSetting
import ui.screen.moreSettings.component.HomeCardArtworkSetting
import ui.screen.moreSettings.component.ThemePaletteSetting
import ui.screen.moreSettings.util.LocaleHelper
import kotlin.math.roundToInt

enum class PreferenceCategory(val titleRes: Int) {
    Appearance(R.string.settings_category_appearance),
    Display(R.string.settings_category_display),
    Advanced(R.string.settings_category_security),
    WebUI(R.string.settings_category_webui),
}

@Composable
fun MoreSettingsScreen(navigator: ManagerNavigator) {
    var category by rememberSaveable { mutableStateOf(PreferenceCategory.Appearance) }
    val categories = if (BuildConfig.DEBUG) PreferenceCategory.entries else PreferenceCategory.entries.filterNot { it == PreferenceCategory.WebUI }
    Page(topBar = {
        PageBar(
            title = { PageTitle(stringResource(R.string.settings)) },
            navigationIcon = { PageBackButton(navigator::popBackStack) },
            accessories = {
                PageTabs(
                    labels = categories.map { stringResource(it.titleRes) },
                    selected = categories.indexOf(category).coerceAtLeast(0),
                    onSelected = { category = categories[it] },
                )
            },
        )
    }) { padding -> MoreSettingsContent(category, contentPadding = padding) }
}

@Composable
fun MoreSettingsContent(
    category: PreferenceCategory,
    scrollable: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
) {
    val context = LocalContext.current
    val scroll = if (scrollable) Modifier.fillMaxSize().verticalScroll(rememberScrollState()) else Modifier.fillMaxWidth()
    Column(scroll.padding(contentPadding).padding(bottom = 24.dp)) {
        when (category) {
            PreferenceCategory.Appearance -> AppearanceSettings()
            PreferenceCategory.Display -> DisplaySettings()
            PreferenceCategory.Advanced -> KsuIsValid { SecuritySettings() }
            PreferenceCategory.WebUI -> if (BuildConfig.DEBUG) KsuIsValid {
                val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
                val debug = remember { mutableStateOf(prefs.getBoolean("enable_web_debugging", false)) }
                PageGroup(title = stringResource(R.string.settings_category_webui)) {
                    ToggleRow(title = stringResource(R.string.enable_web_debugging), summary = stringResource(R.string.enable_web_debugging_summary), checked = debug.value) {
                        prefs.edit { putBoolean("enable_web_debugging", it) }
                        debug.value = it
                    }
                    if (debug.value && prefs.getString("webui_engine", "wx") == "wx") {
                        Divider()
                        BooleanPreference("use_webuix_eruda", R.string.use_webuix_eruda, R.string.use_webuix_eruda_summary)
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSettings() {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var themeDialog by rememberSaveable { mutableStateOf(false) }
    var languageDialog by rememberSaveable { mutableStateOf(false) }
    var dpiDialog by rememberSaveable { mutableStateOf(false) }
    var navigationDialog by rememberSaveable { mutableStateOf(false) }
    val navigationStyle by rememberNavigationBarStyle()
    val navigationLabels = listOf(stringResource(R.string.nav_style_glass), stringResource(R.string.nav_style_floating_drawer))
    val navigationTitle = stringResource(R.string.nav_style_title)
    val systemDpi = LocalConfiguration.current.densityDpi
    val currentDpi = remember(prefs, systemDpi) { prefs.getInt("app_dpi", systemDpi) }
    var dpiProgress by rememberSaveable(currentDpi) { mutableFloatStateOf(currentDpi.toFloat().coerceIn(160f, 640f)) }
    val dpi = dpiProgress.roundToInt()
    val themeMode = ThemePreference.mode()
    val themes = listOf(stringResource(R.string.theme_follow_system), stringResource(R.string.theme_light), stringResource(R.string.theme_dark))
    val locale = LocaleHelper.getCurrentAppLocale(context)
    val system = stringResource(R.string.language_system_default)
    PageGroup {
        PreferenceLink(stringResource(R.string.theme_mode), themes[themeMode.ordinal], CouiIcons.Outlined.DarkLight) { themeDialog = true }
        Divider()
        ThemePaletteSetting()
        Divider()
        AppBackgroundSetting()
        Divider()
        PreferenceLink(stringResource(R.string.settings_language), locale?.getDisplayName(locale) ?: system, CouiIcons.Outlined.Translate) {
            if (LocaleHelper.useSystemLanguageSettings) LocaleHelper.launchSystemLanguageSettings(context) else languageDialog = true
        }
        Divider()
        HomeCardArtworkSetting()
        Divider()
        PreferenceLink(navigationTitle, navigationLabels[navigationStyle.ordinal], AppGlyph.BottomBar) { navigationDialog = true }
    }
    FontAppearanceSetting()
    val dpiLabel = stringResource(R.string.app_dpi_title)
    PageGroup(title = dpiLabel, footer = stringResource(R.string.app_dpi_summary)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppText("$dpi dpi", style = ZysuType.heading)
            Slider(
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = dpiLabel },
                value = dpiProgress,
                onValueChange = { dpiProgress = it },
                valueRange = 160f..640f,
            )
            ActionButton(enabled = dpi != currentDpi, onClick = { dpiDialog = true }) { AppText(stringResource(R.string.dpi_apply_settings)) }
        }
    }
    SingleChoiceDialog(
        visible = navigationDialog,
        title = navigationTitle,
        items = NavigationBarStyle.entries.map { CouiSingleChoiceItem(it, navigationLabels[it.ordinal]) },
        selectedValue = navigationStyle,
        onItemSelected = { NavigationBarStylePreferences.set(context, it); navigationDialog = false },
        onDismissRequest = { navigationDialog = false },
    )
    SingleChoiceDialog(
        visible = themeDialog,
        title = stringResource(R.string.theme_mode),
        items = ThemeMode.entries.map { CouiSingleChoiceItem(it, themes[it.ordinal]) },
        selectedValue = themeMode,
        onItemSelected = { ThemePreference.save(context, it); themeDialog = false },
        onDismissRequest = { themeDialog = false },
    )
    val locales = remember(context) { LocaleHelper.supportedAppLocales() }
    SingleChoiceDialog(
        visible = languageDialog,
        title = stringResource(R.string.settings_language),
        items = listOf(CouiSingleChoiceItem("system", system)) + locales.map { language ->
            CouiSingleChoiceItem(language.toLanguageTag().replace('-', '_'), language.getDisplayName(language))
        },
        selectedValue = locale?.toLanguageTag()?.replace('-', '_') ?: "system",
        onItemSelected = {
            prefs.edit { putString("app_locale", it) }
            languageDialog = false
            LocaleHelper.restartActivity(context)
        },
        onDismissRequest = { languageDialog = false },
    )
    ManagerDialog(
        visible = dpiDialog, title = stringResource(R.string.dpi_confirm_title),
        message = stringResource(R.string.dpi_confirm_message, currentDpi, dpi) + "\n\n" + stringResource(R.string.dpi_confirm_summary),
        onDismissRequest = { dpiDialog = false },
        secondary = CouiDialogAction(stringResource(android.R.string.cancel), { dpiDialog = false }),
        primary = CouiDialogAction(stringResource(R.string.confirm), {
            prefs.edit { putInt("app_dpi", dpi) }
            dpiDialog = false
            activity?.recreate()
        }, style = CouiDialogActionStyle.Primary),
    )
}

@Composable
private fun DisplaySettings() {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var lines by remember { mutableIntStateOf(prefs.getInt("module_description_max_lines", 4).coerceIn(1, 5)) }
    PageGroup(title = stringResource(R.string.appearance_display_modules)) {
        BooleanPreference("show_more_module_info", R.string.show_more_module_info, R.string.show_more_module_info_summary)
        Divider()
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val linesLabel = stringResource(R.string.settings_module_description_max_lines)
            AppText(linesLabel, style = ZysuType.heading)
            AppText(stringResource(R.string.settings_module_description_max_lines_summary), style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant)
            AppText("$lines ${stringResource(R.string.unit_lines)}", style = ZysuType.caption)
            Slider(
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = linesLabel },
                value = lines.toFloat(),
                onValueChange = { lines = it.roundToInt() },
                valueRange = 1f..5f,
                steps = 3,
                onValueChangeFinished = { prefs.edit { putInt("module_description_max_lines", lines) } },
            )
        }
        Divider()
        BooleanPreference("is_hide_tag_row", R.string.hide_tag_card, R.string.hide_tag_card_summary)
    }
    PageGroup(title = stringResource(R.string.home)) {
        BooleanPreference("home_show_device_details", R.string.appearance_home_details, R.string.appearance_home_details_summary)
        Divider()
        BooleanPreference("is_hide_version", R.string.hide_kernel_kernelsu_version, R.string.hide_kernel_kernelsu_version_summary)
        Divider()
        BooleanPreference("is_hide_link_card", R.string.hide_link_card, R.string.hide_link_card_summary)
        Divider()
        BooleanPreference("is_hide_other_info", R.string.hide_other_info, R.string.hide_other_info_summary)
        Divider()
        BooleanPreference("is_hide_seccomp_status", R.string.hide_seccomp_status, R.string.hide_seccomp_status_summary)
        Divider()
        BooleanPreference("is_hide_zygisk_Implement", R.string.hide_zygisk_implement, R.string.hide_zygisk_implement_summary)
        Divider()
        BooleanPreference("is_hide_meta_module_Implement", R.string.hide_meta_module_implement, R.string.hide_meta_module_implement_summary)
    }
}

@Composable
private fun BooleanPreference(key: String, title: Int, summary: Int) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var checked by remember(prefs, key) { mutableStateOf(prefs.getBoolean(key, false)) }
    ToggleRow(title = stringResource(title), summary = stringResource(summary), checked = checked) {
        prefs.edit { putBoolean(key, it) }
        checked = it
    }
}

@Composable
private fun SecuritySettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var changing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { enabled = withContext(Dispatchers.IO) { isSELinuxEnforcing() } }
    PageGroup {
        ToggleRow(title = stringResource(R.string.selinux), checked = enabled == true, enabled = enabled != null && !changing,
            summary = stringResource(if (enabled == true) R.string.selinux_enabled else R.string.selinux_disabled)) { next ->
            changing = true
            scope.launch {
                val success = withContext(Dispatchers.IO) { withRootShell { ShellUtils.fastCmdResult(it, if (next) "setenforce 1" else "setenforce 0") } }
                if (success) enabled = next
                val message = if (!success) R.string.selinux_change_failed else if (next) R.string.selinux_enabled_toast else R.string.selinux_disabled_toast
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                changing = false
            }
        }
    }
}

@Composable
private fun PreferenceLink(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Item(onClick = onClick, icon = { Glyph(icon, null) },
        title = { AppText(title, style = ZysuType.heading) },
        summary = { AppText(value, style = ZysuType.supporting, color = CouiTheme.colorScheme.onSurfaceVariant) },
        trailing = { Glyph(CouiIcons.Outlined.Next, null) })
}
