package com.zying.zysu.ui.screen

import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.zying.zysu.KernelVersion
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.integrity.KsudIntegrity
import com.zying.zysu.integrity.KsudIntegrityStatus
import com.zying.zysu.superkey.SuperKeyHelper
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.sumh.HomeSUMHCard
import com.zying.zysu.ui.component.KsudStatusCard
import com.zying.zysu.ui.component.rememberConfirmDialog
import com.zying.zysu.ui.component.clickHapticFeedback
import com.zying.zysu.ui.util.LocalSnackbarHost
import com.zying.zysu.ui.util.KsuCli
import com.zying.zysu.ui.util.checkNewVersion
import com.zying.zysu.ui.util.module.LatestVersionInfo
import com.zying.zysu.ui.util.reboot
import com.zying.zysu.ui.viewmodel.HomeViewModel
import com.zying.zysu.ui.screen.home.*
import com.zying.zysu.ui.component.SuperKeyDialog
import com.zying.zysu.ui.component.rememberSuperKeyDialog
import com.zying.zysu.ui.component.SuperKeyAuthResult
import com.zying.zysu.ui.activity.util.AppData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * @author ShirkNeko
 * @date 2025/9/29.
 */
@Composable
fun HomeScreen(navigator: ManagerNavigator) {
    val context = LocalContext.current
    val viewModel = viewModel<HomeViewModel>()
    val coroutineScope = rememberCoroutineScope()
    val ksudIntegrityStatus by KsudIntegrity.status.collectAsState()
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            coroutineScope.launch {
                KsudIntegrity.refresh(context, notifyOnMismatch = false)
            }
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            viewModel.loadUserSettings(context)
            viewModel.loadCoreData()?.join()
            viewModel.loadExtendedData(context)?.join()
            // A retained Home tab must reflect grants/revocations made on another tab.
            viewModel.autoRefreshIfNeeded(context, forceRefresh = true)
            while (isActive) {
                delay(15_000)
                viewModel.autoRefreshIfNeeded(context)
            }
        }
    }

    val homeRefreshKey by viewModel.dataRefreshTrigger.collectAsState()
    var hasLoadedCore by remember(viewModel) { mutableStateOf(false) }
    var hasLoadedExtended by remember(viewModel) { mutableStateOf(false) }
    LaunchedEffect(viewModel.isCoreDataLoaded, viewModel.isExtendedDataLoaded) {
        if (viewModel.isCoreDataLoaded) hasLoadedCore = true
        if (viewModel.isExtendedDataLoaded) hasLoadedExtended = true
    }
    // SuperKey 对话框
    val superKeyDialog = rememberSuperKeyDialog()
    var superKeyAuthSuccess by remember { mutableStateOf(false) }
    val snackbarHostState = LocalSnackbarHost.current

    LaunchedEffect(viewModel.isCoreDataLoaded, superKeyAuthSuccess) {
        if (viewModel.isCoreDataLoaded) {
            KsudIntegrity.refresh(context, notifyOnMismatch = false)
        }
    }

    LaunchedEffect(viewModel.isCoreDataLoaded, viewModel.systemStatus.ksuVersion) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            viewModel.isCoreDataLoaded &&
            viewModel.systemStatus.ksuVersion != null &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
            if (!preferences.getBoolean(
                    KsudIntegrity.NOTIFICATION_PERMISSION_REQUESTED,
                    false,
                )
            ) {
                preferences.edit {
                    putBoolean(KsudIntegrity.NOTIFICATION_PERMISSION_REQUESTED, true)
                }
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // 检查内核是否配置了 SuperKey / 签名（异步，避免阻塞主线程）
    val isSuperKeyConfigured by produceState(initialValue = false) {
        value = withContext(Dispatchers.IO) { Natives.isSuperKeyConfigured() }
    }
    val isSignatureOk by produceState(initialValue = false) {
        value = withContext(Dispatchers.IO) { Natives.isSignatureOk() }
    }
    SuperKeyDialog(
        state = superKeyDialog,
        onAuthenticate = { superKey ->
            // 在 IO 线程执行 Native 调用，避免阻塞主线程
            try {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val success = Natives.authenticateSuperKey(superKey)
                    if (success) {
                        SuperKeyHelper.saveAuthenticatedSuperKey(context, superKey)
                    }
                    success
                }
            } catch (e: Exception) {
                android.util.Log.e("SuperKey", "Authentication error", e)
                false
            }
        },
        onResult = { result ->
            when (result) {
                is SuperKeyAuthResult.Success -> {
                    superKeyAuthSuccess = true
                    // 强制刷新状态 - 认证成功后需要重新创建 Shell
                    coroutineScope.launch {
                        // 等待内核状态更新
                        delay(100)
                        // 重新创建 Shell（之前的 Shell 没有 root 权限）
                        withContext(Dispatchers.IO) {
                            KsuCli.refreshShells()
                        }
                        // 强制刷新数据
                        viewModel.refreshData(context, forceRefresh = true)
                        withContext(Dispatchers.IO) {
                            AppData.DataRefreshManager.refreshData()
                        }
                    }
                }
                is SuperKeyAuthResult.Error -> {
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(result.message)
                    }
                }
                SuperKeyAuthResult.Canceled -> {}
            }
        }
    )

    // 自动尝试用保存的 SuperKey 认证
    LaunchedEffect(viewModel.isCoreDataLoaded) {
        if (viewModel.isCoreDataLoaded && !viewModel.systemStatus.isManager) {
            val savedKey = SuperKeyHelper.getSavedSuperKey(context)
            if (savedKey != null) {
                try {
                    // 在 IO 线程执行 Native 调用和 Shell 刷新
                    val success = withContext(Dispatchers.IO) {
                        val authSuccess = Natives.authenticateSuperKey(savedKey)
                        if (authSuccess) {
                            SuperKeyHelper.saveAuthenticatedSuperKey(context, savedKey)
                            // 重新创建 Shell（之前的 Shell 没有 root 权限）
                            KsuCli.refreshShells()
                        }
                        authSuccess
                    }
                    if (success) {
                        superKeyAuthSuccess = true
                        // 强制刷新数据
                        viewModel.refreshData(context, forceRefresh = true)
                        withContext(Dispatchers.IO) {
                            AppData.DataRefreshManager.refreshData()
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("SuperKey", "Auto-auth error", e)
                }
            }
        }
    }

    val scrollState = rememberScrollState()

    Page(
        topBar = {
            HomeHeader(showReboot = viewModel.systemStatus.isManager && viewModel.systemStatus.ksuVersion != null)
        },
    ) { innerPadding ->
        RefreshRegion(
            isRefreshing = viewModel.isRefreshing,
            onRefresh = { viewModel.onPullRefresh(context) },
            indicatorTopPadding = innerPadding.calculateTopPadding(),
            modifier = Modifier
                .fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(innerPadding)
                    .wrapContentWidth(Alignment.CenterHorizontally)
                    .widthIn(max = HomeMaxWidth)

                    .padding(horizontal = HomeHorizontalPadding)
                    .padding(top = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (viewModel.isCoreDataLoaded || hasLoadedCore) {
                    val needsSuperKeyAuth = !viewModel.systemStatus.isManager && !superKeyAuthSuccess && viewModel.systemStatus.ksuVersion == null
                    val layoutState = homeLayoutState(
                        viewModel,
                        isSignatureOk = isSignatureOk,
                        isSuperKeyMode = isSuperKeyConfigured || superKeyAuthSuccess,
                        needsAuthentication = needsSuperKeyAuth,
                    )
                    HomeOverview(
                        state = layoutState,
                        onInstall = { navigator.navigate(ManagerRoute.Install) },
                        onAuthenticate = { superKeyDialog.show() },
                        daemon = { KsudSummaryCard(it, ksudIntegrityStatus, homeRefreshKey, viewModel) },
                        kernel = { HomeSUMHCard(it,
                            canReadStatus = viewModel.systemStatus.isManager && viewModel.systemStatus.ksuVersion != null,
                            refreshKey = homeRefreshKey) },
                        warnings = {
                            if (ksudIntegrityStatus == KsudIntegrityStatus.MISMATCH) WarningCard(stringResource(R.string.ksud_integrity_warning))
                            if (viewModel.systemStatus.requireNewKernel) WarningCard(stringResource(R.string.require_kernel_version),
                                onClick = { navigator.navigate(ManagerRoute.Install) })
                            if (viewModel.systemStatus.requireNewManager) WarningCard(stringResource(R.string.require_manager_version))
                            if (viewModel.systemStatus.showLkmUpdate) WarningCard(stringResource(R.string.home_lkm_update_available),
                                color = CouiTheme.colorScheme.accent, onClick = { navigator.navigate(ManagerRoute.Install) })
                            if (viewModel.systemStatus.ksuVersion != null && !viewModel.systemStatus.isRootAvailable) WarningCard(stringResource(R.string.grant_root_failed))
                            if (viewModel.informationLoadFailed) WarningCard(stringResource(R.string.home_load_retry), onClick = { viewModel.onPullRefresh(context) })
                        },
                    )
                }
                if ((viewModel.isExtendedDataLoaded || hasLoadedExtended) &&
                    context.getSharedPreferences("settings", Context.MODE_PRIVATE).getBoolean("check_update", true)) {
                    UpdateCard()
                }

                if (viewModel.isExtendedDataLoaded || hasLoadedExtended) {
                    // 链接卡片
                    if (!viewModel.isHideLinkCard) {
                        Panel(
                            modifier = Modifier,
                            shape = CouiPageDefaults.shape,
                            color = CouiTheme.colorScheme.card,
                        ) {
                            ContributionCard()
                            Divider(
                                modifier = Modifier.padding(start = 56.dp, end = 16.dp),
                                color = CouiTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                            )
                            DonateCard()
                        }
                    }
                }

                if (!viewModel.isExtendedDataLoaded && !hasLoadedExtended) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ActivityIndicator()
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun UpdateCard() {
    val context = LocalContext.current
    val latestVersionInfo = LatestVersionInfo()
    val newVersion by produceState(initialValue = latestVersionInfo) {
        value = withContext(Dispatchers.IO) {
            checkNewVersion()
        }
    }

    val currentVersionCode = getManagerVersion(context).second
    val newVersionCode = newVersion.versionCode
    val newVersionUrl = newVersion.downloadUrl
    val changelog = newVersion.changelog

    val uriHandler = LocalUriHandler.current
    val title = stringResource(id = R.string.module_changelog)
    val updateText = stringResource(id = R.string.module_update)

    AnimatedVisibility(
        visible = newVersionCode > currentVersionCode,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(120))
    ) {
        val updateDialog = rememberConfirmDialog(onConfirm = { uriHandler.openUri(newVersionUrl) })
        WarningCard(
            message = stringResource(id = R.string.new_version_available).format(newVersionCode),
            color = CouiTheme.colorScheme.outlineVariant,
            onClick = {
                if (changelog.isEmpty()) {
                    uriHandler.openUri(newVersionUrl)
                } else {
                    updateDialog.showConfirm(
                        title = title,
                        content = changelog,
                        markdown = true,
                        confirm = updateText
                    )
                }
            }
        )
    }
}

@Composable
internal fun HomeHeader(showReboot: Boolean) {
    PageBar(
        title = { PageTitle(stringResource(R.string.app_name)) },
        expanded = true,
        actions = {
            if (showReboot) {
                var open by remember { mutableStateOf(false) }
                val anchor = rememberCouiMenuAnchor()
                GlyphButton(
                    onClick = { open = true },
                    modifier = Modifier.couiMenuAnchor(anchor),
                ) {
                    Glyph(
                        AppGlyph.PowerSettingsNew,
                        stringResource(R.string.reboot),
                    )
                }
                val options = listOf(R.string.reboot to "", R.string.reboot_recovery to "recovery",
                    R.string.reboot_bootloader to "bootloader", R.string.reboot_fastbootd to "fastboot",
                    R.string.reboot_download to "download", R.string.reboot_edl to "edl")
                ActionMenu(expanded = open, onDismissRequest = { open = false }, anchor = anchor) {
                    options.forEach { (label, reason) ->
                        add(CouiMenuItem(value = { open = false; reboot(reason); Unit }, text = stringResource(label)))
                    }
                }
            }
        },
    )
}

@Composable
fun WarningCard(
    message: String,
    color: Color = ZysuColors.danger,
    onClick: (() -> Unit)? = null
) {
    Panel(
        modifier = Modifier,
        shape = CouiPageDefaults.shape,
        color = CouiTheme.colorScheme.card,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(onClick?.let { Modifier.clickable { it() } } ?: Modifier)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Glyph(
                imageVector = AppGlyph.Warning,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            AppText(
                text = message,
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HomeLinkRow(
    title: String,
    content: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Glyph(
            imageVector = icon,
            contentDescription = null,
            tint = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            AppText(text = title, style = ZysuType.heading)
            AppText(
                text = content,
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurfaceVariant,
            )
        }
        Glyph(
            imageVector = AppGlyph.NavigateNext,
            contentDescription = null,
            tint = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun ContributionCard() {
    val uriHandler = LocalUriHandler.current
    HomeLinkRow(
        title = stringResource(R.string.home_ContributionCard_kernelsu),
        content = stringResource(R.string.home_click_to_ContributionCard_kernelsu),
        icon = AppGlyph.Code,
        onClick = { uriHandler.openUri("https://github.com/wuluoy-creator/ZySU") },
    )
}

@Composable
fun DonateCard() {
    val uriHandler = LocalUriHandler.current
    HomeLinkRow(
        title = stringResource(R.string.home_support_title),
        content = stringResource(R.string.home_support_content),
        icon = AppGlyph.FavoriteBorder,
        onClick = { uriHandler.openUri("https://patreon.com/weishu") },
    )
}

@Composable
private fun homeLayoutState(
    viewModel: HomeViewModel,
    isSignatureOk: Boolean,
    isSuperKeyMode: Boolean,
    needsAuthentication: Boolean,
): HomeOverviewState {
    val system = viewModel.systemStatus
    val info = viewModel.systemInfo
    val installed = system.ksuVersion != null
    val unknown = stringResource(R.string.home_reading_unavailable)
    fun String.readable() = takeUnless { it.isBlank() || it == "Unknown" } ?: unknown
    val version = system.ksuFullVersion?.takeIf { installed && !viewModel.isHideVersion }?.let {
        HomeFact("kernel-module", stringResource(R.string.home_layout_kernel_module), buildString {
            append(it)
            append("\n")
            append(stringResource(R.string.home_status_build_api, system.ksuVersion ?: 0, system.kernelUapiVersion))
        }, homeReleaseLabel(it))
    }
    val badges = if (viewModel.isHideOtherInfo) emptyList() else buildList {
        if (installed && isSignatureOk) add(stringResource(R.string.home_auth_signature_tag))
        if (installed && isSuperKeyMode) add(stringResource(R.string.home_auth_superkey_tag))
        if (installed && system.showCustomLkmBadge) add(stringResource(R.string.home_lkm_custom))
    }
    val facts = buildList {
        add(HomeFact("device", stringResource(R.string.home_device_model), info.deviceModel.readable()))
        add(HomeFact("kernel", stringResource(R.string.home_kernel), info.kernelRelease.readable(), homeReleaseLabel(info.kernelRelease.readable())))
        add(HomeFact("selinux", stringResource(R.string.home_selinux_status), info.seLinuxStatus.readable()))
        val managerVersion = info.managerVersion.first.readable()
        add(HomeFact("manager", stringResource(R.string.home_manager_version), buildString {
            append(managerVersion)
            if (info.managerVersion.second > 0) {
                append("\n")
                append(stringResource(R.string.home_status_build_api, info.managerVersion.second.toInt(), system.managerUapiVersion))
            }
        }, homeReleaseLabel(managerVersion)))
        add(HomeFact("android", stringResource(R.string.home_android_version),
            stringResource(R.string.home_android_api, info.androidVersion.readable(), Build.VERSION.SDK_INT)))
        info.workingMode?.takeIf { system.isManager }?.let { add(HomeFact("mode", stringResource(R.string.home_working_mode), it)) }
        if (!viewModel.isHideSeccompStatus) add(HomeFact("seccomp", stringResource(R.string.home_seccomp_status), stringResource(when (info.seccompStatus) {
            -1 -> R.string.seccomp_status_not_supported
            0 -> R.string.seccomp_status_disabled
            1 -> R.string.seccomp_status_strict
            2 -> R.string.seccomp_status_filter
            else -> R.string.seccomp_status_unknown
        })))
        if (!viewModel.isHideZygiskImplement && info.zygiskImplement.isNotBlank() && info.zygiskImplement != "None") {
            add(HomeFact("zygisk", stringResource(R.string.home_zygisk_implement), info.zygiskImplement))
        }
        if (!viewModel.isHideMetaModuleImplement && info.metaModuleImplement.isNotBlank() && info.metaModuleImplement != "None") {
            add(HomeFact("mount", stringResource(R.string.home_meta_module_implement), info.metaModuleImplement))
        }
    }
    val buildFacts = listOf(
        HomeFact("security", stringResource(R.string.home_security_patch), info.securityPatch.readable()),
        HomeFact("architecture", stringResource(R.string.home_architecture), info.architecture.readable()),
        HomeFact("build", stringResource(R.string.home_build_id), info.buildId.readable()),
        HomeFact("fingerprint", stringResource(R.string.home_fingerprint), info.fingerprint.readable()),
    )
    return HomeOverviewState(
        status = HomeStatusPresentation(
            title = stringResource(when { !installed -> R.string.home_not_installed; system.safeMode -> R.string.safe_mode; else -> R.string.home_working }),
            installed = installed, safeMode = system.safeMode, version = version, badges = badges,
            needsAuthentication = needsAuthentication,
        ),
        facts = facts,
        buildFacts = buildFacts,
        showBuildDetails = viewModel.showDeviceDetails,
    )
}

@Composable
private fun KsudSummaryCard(
    modifier: Modifier,
    ksudIntegrityStatus: KsudIntegrityStatus,
    refreshKey: Long,
    viewModel: HomeViewModel,
) {
    val state = viewModel.ksudCardState
    val system = viewModel.systemStatus
    LaunchedEffect(ksudIntegrityStatus, refreshKey) { viewModel.refreshKsudCard() }
    val unavailableReason = when {
        !system.isManager -> stringResource(R.string.home_ksud_requires_manager)
        system.kernelUapiVersion <= 0 || system.kernelUapiVersion != system.managerUapiVersion ->
            stringResource(R.string.home_ksud_incompatible)
        !state.loading && !state.hasBundledDaemon -> stringResource(R.string.home_ksud_not_bundled)
        else -> null
    }
    KsudStatusCard(
        bundledVersion = state.bundledVersion,
        installedVersion = state.installedVersion,
        integrity = ksudIntegrityStatus,
        loading = state.loading,
        syncing = state.syncing,
        syncResult = state.syncResult,
        syncUnavailableReason = unavailableReason,
        onSync = viewModel::syncKsudCard,
        modifier = modifier,
    )
}

fun getManagerVersion(context: Context): Pair<String, Long> {
    val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)!!
    val versionCode = PackageInfoCompat.getLongVersionCode(packageInfo)
    return Pair(packageInfo.versionName!!, versionCode)
}
