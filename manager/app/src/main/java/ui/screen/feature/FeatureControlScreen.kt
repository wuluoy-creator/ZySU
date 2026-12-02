package ui.screen.feature

import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.KsuIsValid
import com.zying.zysu.ui.util.LocalSnackbarHost
import com.zying.zysu.ui.util.getFeatureStatus
import com.zying.zysu.ui.util.getFeatureValue
import com.zying.zysu.ui.util.restartAdbd
import com.zying.zysu.ui.util.setFeatureValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.itos.coui.layout.Group
import com.zying.zysu.ui.component.ToggleRow

internal object FeatureControlState {
    var suLogEnabled by mutableStateOf<Boolean?>(null)
        private set

    fun refreshSuLog() {
        suLogEnabled = getFeatureValue(Natives.FEATURE_SULOG)
    }

    fun updateSuLog(enabled: Boolean) {
        suLogEnabled = enabled
    }
}

internal class FeatureToggleState(initialChecked: Boolean) {
    var checked by mutableStateOf(initialChecked)
    var saving by mutableStateOf(false)
}

@Composable
internal fun rememberFeatureToggleState(
    featureId: Int,
): FeatureToggleState = remember(featureId) {
    val enabled = getFeatureValue(featureId)
    FeatureToggleState(enabled)
}

private fun CoroutineScope.persistFeature(
    state: FeatureToggleState,
    featureId: Int,
    featureName: String,
    kernelEnabled: Boolean,
    relatedStates: List<FeatureToggleState> = emptyList(),
    optimistic: Boolean = false,
    afterPersist: suspend () -> Boolean = { true },
    afterPersistenceFailure: suspend () -> Unit = {},
    afterPostRollback: suspend () -> Unit = {},
    onRuntimeSettled: (Boolean) -> Unit = {},
    onSuccess: suspend () -> Unit = {},
    onFailure: suspend () -> Unit = {}
) {
    val savingStates = relatedStates + state
    if (savingStates.any { it.saving }) return

    val previousKernelEnabled = getFeatureValue(featureId)
    if (optimistic) {
        state.checked = kernelEnabled
    }
    savingStates.forEach { it.saving = true }
    launch(start = CoroutineStart.UNDISPATCHED) {
        // Persistence and required runtime follow-ups must survive leaving this screen.
        val success = withContext(NonCancellable) {
            var persisted = setFeatureValue(featureName, kernelEnabled)
            if (persisted && !afterPersist()) {
                setFeatureValue(featureName, previousKernelEnabled)
                afterPostRollback()
                persisted = false
            } else if (!persisted) {
                afterPersistenceFailure()
            }
            val current = getFeatureValue(featureId)
            onRuntimeSettled(current)
            state.checked = current
            savingStates.forEach { it.saving = false }
            persisted
        }
        if (success) onSuccess() else onFailure()
    }
}

@Composable
fun FeatureControlScreen(navigator: ManagerNavigator) {
    Page(
        topBar = {
            FeatureControlTopBar(onBack = { navigator.popBackStack() }, )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            FeatureControlContent()
        }
    }
}

@Composable
fun FeatureControlContent(
    onSavingChanged: (Boolean) -> Unit = {},
    scrollable: Boolean = true,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHost = LocalSnackbarHost.current

    val selinuxHide = rememberFeatureToggleState(Natives.FEATURE_SELINUX_HIDE)
    var selinuxHideStatus by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(selinuxHide.checked, selinuxHide.saving) {
        selinuxHideStatus = withContext(Dispatchers.IO) {
            Natives.getFeature(Natives.FEATURE_SELINUX_HIDE_STATUS)
        }
    }
    val selinuxHideRuntimeSummary = stringResource(
        when (selinuxHideStatus) {
            0L -> R.string.selinux_hide_runtime_disabled
            1L -> R.string.selinux_hide_runtime_active
            2L -> R.string.selinux_hide_runtime_pending
            3L -> R.string.selinux_hide_runtime_failed
            else -> R.string.selinux_hide_runtime_unknown
        }
    )
    val webViewZygoteUmount = rememberFeatureToggleState(
        Natives.FEATURE_WEBVIEW_ZYGOTE_UMOUNT
    )
    val adbRoot = rememberFeatureToggleState(Natives.FEATURE_ADB_ROOT)
    val shellSuAdbOnly = rememberFeatureToggleState(Natives.FEATURE_SHELL_SU_ADB_ONLY)
    val hideBootloader = rememberFeatureToggleState(Natives.FEATURE_HIDE_BOOTLOADER)

    val saving = listOf(
        selinuxHide, webViewZygoteUmount,
        adbRoot, hideBootloader, shellSuAdbOnly,
    ).any { it.saving }
    val savingCallback by rememberUpdatedState(onSavingChanged)
    SideEffect { savingCallback(saving) }
    DisposableEffect(Unit) {
        onDispose { savingCallback(false) }
    }

    val savedRebootMessage = stringResource(R.string.setting_change_saved_reboot)
    val failedMessage = stringResource(R.string.setting_change_failed)

    Column(
        modifier = (if (scrollable) {
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
        } else {
            Modifier.fillMaxWidth()
        })
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp)
    ) {
        KsuIsValid {
            Group {
                FeatureSwitchItem(
                    featureId = Natives.FEATURE_SELINUX_HIDE,
                    icon = AppGlyph.Security,
                    title = stringResource(R.string.settings_selinux_hide),
                    summary = stringResource(R.string.settings_selinux_hide_summary),
                    runtimeSummary = selinuxHideRuntimeSummary,
                    state = selinuxHide,

                    onChange = { enabled ->
                        scope.persistFeature(
                            state = selinuxHide,
                            featureId = Natives.FEATURE_SELINUX_HIDE,
                            featureName = "selinux_hide",
                            kernelEnabled = enabled,
                            onSuccess = { snackbarHost.showSnackbar(savedRebootMessage) },
                            onFailure = { snackbarHost.showSnackbar(failedMessage) }
                        )
                    }
                )

                FeatureSwitchItem(
                    featureId = Natives.FEATURE_WEBVIEW_ZYGOTE_UMOUNT,
                    icon = AppGlyph.Language,
                    title = stringResource(R.string.settings_webview_zygote_umount),
                    summary = stringResource(R.string.settings_webview_zygote_umount_summary),
                    state = webViewZygoteUmount,
                    onChange = { enabled ->
                        scope.persistFeature(
                            state = webViewZygoteUmount,
                            featureId = Natives.FEATURE_WEBVIEW_ZYGOTE_UMOUNT,
                            featureName = "webview_zygote_umount",
                            kernelEnabled = enabled,
                            onSuccess = { snackbarHost.showSnackbar(savedRebootMessage) },
                            onFailure = { snackbarHost.showSnackbar(failedMessage) }
                        )
                    }
                )

                FeatureSwitchItem(
                    featureId = Natives.FEATURE_SHELL_SU_ADB_ONLY,
                    icon = AppGlyph.Security,
                    title = stringResource(R.string.settings_shell_su_adb_only),
                    summary = stringResource(R.string.settings_shell_su_adb_only_summary),
                    state = shellSuAdbOnly,
                    onChange = { checked ->
                        scope.persistFeature(
                            state = shellSuAdbOnly,
                            featureId = Natives.FEATURE_SHELL_SU_ADB_ONLY,
                            featureName = "shell_su_adb_only",
                            kernelEnabled = checked,
                            onFailure = { snackbarHost.showSnackbar(failedMessage) },
                        )
                    },
                )

                FeatureSwitchItem(
                    featureId = Natives.FEATURE_ADB_ROOT,
                    icon = AppGlyph.DeveloperMode,
                    title = stringResource(R.string.settings_adb_root),
                    summary = stringResource(R.string.settings_adb_root_summary),
                    state = adbRoot,

                    onChange = { enabled ->
                        scope.persistFeature(
                            state = adbRoot,
                            featureId = Natives.FEATURE_ADB_ROOT,
                            featureName = "adb_root",
                            kernelEnabled = enabled,
                            afterPersist = {
                                withContext(Dispatchers.IO) { restartAdbd() }
                            },
                            afterPostRollback = {
                                withContext(Dispatchers.IO) { restartAdbd() }
                            },
                            onFailure = {
                                snackbarHost.showSnackbar(failedMessage)
                            }
                        )
                    }
                )
            }

            Group {
                FeatureSwitchItem(
                    featureId = Natives.FEATURE_HIDE_BOOTLOADER,
                    icon = AppGlyph.Lock,
                    title = stringResource(R.string.hide_bl_title),
                    summary = if (hideBootloader.checked) {
                        stringResource(R.string.hide_bl_enabled)
                    } else {
                        stringResource(R.string.hide_bl_disabled)
                    },
                    state = hideBootloader,

                    onChange = { enabled ->
                        scope.persistFeature(
                            state = hideBootloader,
                            featureId = Natives.FEATURE_HIDE_BOOTLOADER,
                            featureName = "hide_bootloader",
                            kernelEnabled = enabled,
                            onSuccess = {
                                Toast.makeText(
                                    context,
                                    if (enabled) {
                                        R.string.hide_bl_enabled_toast
                                    } else {
                                        R.string.hide_bl_disabled_toast
                                    },
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onFailure = {
                                Toast.makeText(
                                    context,
                                    R.string.hide_bl_change_failed,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        )
                    }
                )
            }
        }

        if (scrollable) Spacer(modifier = Modifier.height(8.dp))
    }

}

/** Native isolation controls embedded beside the shared SUMH settings. */
@Composable
internal fun IsolationKernelSettings(
    enabled: Boolean = true,
    onSavingChanged: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val snackbarHost = LocalSnackbarHost.current
    val unshareMnt = rememberFeatureToggleState(Natives.FEATURE_UNSHARE_MNT)
    val ksmSupported = remember { getFeatureStatus(Natives.FEATURE_SUMH_SUCOMPAT) == "supported" }
    var suPathSaving by remember { mutableStateOf(false) }
    val saving = unshareMnt.saving || suPathSaving
    val savingCallback by rememberUpdatedState(onSavingChanged)
    SideEffect { savingCallback(saving) }
    DisposableEffect(Unit) { onDispose { savingCallback(false) } }
    val failedMessage = stringResource(R.string.setting_change_failed)

    FeatureSwitchItem(
        featureId = Natives.FEATURE_UNSHARE_MNT,
        icon = ImageVector.vectorResource(R.drawable.ic_mount_view_cleanup),
        title = stringResource(R.string.settings_unshare_mnt),
        summary = stringResource(R.string.settings_unshare_mnt_summary),
        state = unshareMnt,

        enabled = enabled && !saving,
        onChange = { checked ->
            if (enabled && !unshareMnt.saving && !suPathSaving) {
                scope.persistFeature(
                    state = unshareMnt,
                    featureId = Natives.FEATURE_UNSHARE_MNT,
                    featureName = "unshare_mnt",
                    kernelEnabled = checked,
                    onFailure = { snackbarHost.showSnackbar(failedMessage) },
                )
            }
        },
    )
    if (ksmSupported) {
        SuPathSetting(
            enabled = enabled && !saving,
            onSavingChange = { suPathSaving = it },
        )
    }
}

@Composable
internal fun SuperuserLogSetting(
    enabled: Boolean = true,

    onSavingChanged: (Boolean) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val suLog = rememberFeatureToggleState(Natives.FEATURE_SULOG)
    val savingCallback by rememberUpdatedState(onSavingChanged)
    SideEffect { savingCallback(suLog.saving) }
    DisposableEffect(Unit) { onDispose { savingCallback(false) } }

    FeatureSwitchItem(
        featureId = Natives.FEATURE_SULOG,
        icon = AppGlyph.Visibility,
        title = stringResource(R.string.settings_disable_sulog),
        summary = stringResource(R.string.settings_disable_sulog_summary),
        state = suLog,

        enabled = enabled,
        onChange = { checked ->
            if (enabled && !suLog.saving) {
                scope.persistFeature(
                    state = suLog,
                    featureId = Natives.FEATURE_SULOG,
                    featureName = "sulog",
                    kernelEnabled = checked,
                    onRuntimeSettled = FeatureControlState::updateSuLog,
                )
            }
        },
    )
}

@Composable
private fun FeatureSwitchItem(
    featureId: Int,
    icon: ImageVector,
    title: String,
    summary: String,
    state: FeatureToggleState,

    enabled: Boolean = true,
    runtimeSummary: String? = null,
    onChange: (Boolean) -> Unit
) {
    val status = remember(featureId) { getFeatureStatus(featureId) }
    val baseSummary = when (status) {
        "unsupported" -> stringResource(R.string.feature_status_unsupported_summary)
        "managed" -> stringResource(R.string.feature_status_managed_summary)
        "forced" -> stringResource(R.string.feature_status_forced_summary)
        else -> summary
    }
    val renderedSummary = if (runtimeSummary == null) baseSummary else "$baseSummary\n$runtimeSummary"

    ToggleRow(
        icon = icon,
        title = title,
        summary = renderedSummary,
        checked = state.checked,
        enabled = enabled && status == "supported" && !state.saving,
        onCheckedChange = onChange,
    )
}

@Composable
private fun FeatureControlTopBar(
    onBack: () -> Unit,

) {
    val title: @Composable () -> Unit = {
        PageTitle(text = stringResource(R.string.feature_control))
    }
    val navigationIcon: @Composable () -> Unit = {
        GlyphButton(onClick = onBack) {
            Glyph(
                imageVector = AppGlyph.ArrowBack,
                contentDescription = stringResource(R.string.back),
            )
        }
    }
    PageBar(
        title = title,
        navigationIcon = navigationIcon,
    )
}
