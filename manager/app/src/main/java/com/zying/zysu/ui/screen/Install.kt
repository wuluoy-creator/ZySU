package com.zying.zysu.ui.screen

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.maxkeppeker.sheets.core.models.base.Header
import com.maxkeppeker.sheets.core.models.base.rememberUseCaseState
import com.maxkeppeler.sheets.list.ListDialog
import com.maxkeppeler.sheets.list.models.ListOption
import com.maxkeppeler.sheets.list.models.ListSelection
import com.ramcosta.composedestinations.annotation.Destination
import com.ramcosta.composedestinations.annotation.RootGraph
import com.ramcosta.composedestinations.generated.destinations.FlashScreenDestination
import com.ramcosta.composedestinations.generated.destinations.PartitionManagerScreenDestination
import com.ramcosta.composedestinations.navigation.DestinationsNavigator
import com.ramcosta.composedestinations.navigation.EmptyDestinationsNavigator
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.superkey.SuperKeyHelper
import com.zying.zysu.superkey.encodeSuperKey
import com.zying.zysu.ui.component.DialogHandle
import com.zying.zysu.ui.component.SuperDropdown
import com.zying.zysu.ui.component.YukiIcon
import com.zying.zysu.ui.component.YukiPageScaffold
import com.zying.zysu.ui.component.YukiPanel
import com.zying.zysu.ui.component.YukiTopAppBar
import com.zying.zysu.ui.component.YukiTopBarTitle
import com.zying.zysu.ui.component.YukiSwitch
import com.zying.zysu.ui.component.YukiAlertDialog
import com.zying.zysu.ui.component.YukiDialogTheme
import com.zying.zysu.ui.component.rememberConfirmDialog
import com.zying.zysu.ui.component.rememberCustomDialog
import com.zying.zysu.ui.component.rememberLoadingDialog
import com.zying.zysu.ui.component.performClickHapticFeedback
import com.zying.zysu.ui.theme.CardConfig
import com.zying.zysu.ui.theme.CardConfig.cardAlpha
import com.zying.zysu.ui.theme.ExpressiveListGroupMinHeight
import com.zying.zysu.ui.theme.CardConfig.cardElevation
import com.zying.zysu.ui.theme.ThemeConfig
import com.zying.zysu.ui.theme.ThemeColors
import com.zying.zysu.ui.theme.ThemeManager
import com.zying.zysu.ui.theme.getCardColors
import com.zying.zysu.ui.theme.getCardBorder
import com.zying.zysu.ui.theme.getCardElevation
import com.zying.zysu.ui.theme.isExpressiveUi
import com.zying.zysu.ui.util.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * @author ShirkNeko
 * @date 2025/5/31.
 */

@OptIn(ExperimentalMaterial3Api::class)
@Destination<RootGraph>
@Composable
fun InstallScreen(
    navigator: DestinationsNavigator,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val coroutineScope = rememberCoroutineScope()
    val loadingDialog = rememberLoadingDialog()
    var installMethod by remember { mutableStateOf<InstallMethod?>(null) }
    var lkmSelection by remember { mutableStateOf<LkmSelection>(LkmSelection.KmiNone) }
    var isResolvingKmi by remember { mutableStateOf(false) }
    var showRebootDialog by remember { mutableStateOf(false) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var downloadUrl by remember { mutableStateOf("") }
    var remotePartitions by remember { mutableStateOf<List<String>>(emptyList()) }
    var remotePartitionSelectionIndex by remember { mutableIntStateOf(0) }

    if (showRebootDialog) {
        RebootDialog(
            show = true,
            onDismiss = { showRebootDialog = false },
            onConfirm = {
                showRebootDialog = false
                reboot()
            }
        )
    }

    var partitionSelectionIndex by remember { mutableIntStateOf(0) }
    var partitionsState by remember { mutableStateOf<List<String>>(emptyList()) }
    var hasCustomSelected by remember { mutableStateOf(false) }
    
    // SuperKey for APatch-style authentication.
    // If we've already saved one (previous patch), prefill with a `********`
    // placeholder so the user can re-patch with the same key by just hitting
    // next; any keystroke clears it and falls back to manual input.
    val savedSuperKey = remember {
        SuperKeyHelper.getSavedPatchSuperKey(context)
    }
    var usingSavedKey by remember { mutableStateOf(!savedSuperKey.isNullOrEmpty()) }
    var superKey by remember { mutableStateOf("") }
    val effectiveSuperKey = if (usingSavedKey) savedSuperKey.orEmpty() else superKey
    val isSuperKeyValid = encodeSuperKey(effectiveSuperKey) != null
    var showSuperKeyInput by remember { mutableStateOf(false) }
    // Signature bypass - when enabled, only SuperKey authentication works
    var signatureBypass by remember { mutableStateOf(false) }
    var allowShell by remember { mutableStateOf(false) }
    var enableAdb by remember { mutableStateOf(false) }
    var forceBackup by remember { mutableStateOf(false) }
    var blockModulesEnabled by rememberSaveable { mutableStateOf(false) }
    var blockModules by rememberSaveable { mutableStateOf("") }
    var blockModulesPrefilled by rememberSaveable { mutableStateOf(false) }
    var blockModulesEdited by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!blockModulesPrefilled) {
            blockModulesPrefilled = true
            val suggested = withContext(Dispatchers.IO) {
                runCatching { getSuggestedBlockModules() }.getOrDefault("")
            }
            if (!blockModulesEdited) blockModules = suggested
        }
    }
    val embedLkmInBootByDefault = remember {
        runCatching { Natives.getLoadMode() == Natives.LOAD_MODE_IMAGE_PATCH }
            .getOrDefault(false)
    }
    var embedLkmInBoot by rememberSaveable {
        mutableStateOf(embedLkmInBootByDefault)
    }

    val directKernelMethod = installMethod is InstallMethod.SelectFile ||
        installMethod is InstallMethod.DirectInstall ||
        installMethod is InstallMethod.DirectInstallToInactiveSlot

    LaunchedEffect(installMethod) {
        embedLkmInBoot = directKernelMethod && embedLkmInBootByDefault
    }

    val onInstall: (InstallMethod, LkmSelection, String) -> Unit =
        onInstall@ { method, selectedLkm, targetKmi ->
            if (!isSuperKeyValid) {
                Toast.makeText(context, R.string.superkey_invalid, Toast.LENGTH_LONG).show()
                return@onInstall
            }
            val effectiveBlockModules = effectiveBlockModules(blockModulesEnabled, blockModules)
            if (effectiveBlockModules == null) {
                Toast.makeText(context, R.string.install_block_modules_invalid, Toast.LENGTH_LONG).show()
                return@onInstall
            }
            val isOta = method is InstallMethod.DirectInstallToInactiveSlot
            if (embedLkmInBoot &&
                (method is InstallMethod.SelectFile ||
                    method is InstallMethod.DirectInstall ||
                    method is InstallMethod.DirectInstallToInactiveSlot)
            ) {
                val selectedBoot = (method as? InstallMethod.SelectFile)?.uri
                if (method is InstallMethod.SelectFile && selectedBoot == null) {
                    return@onInstall
                }
                navigator.navigate(
                    FlashScreenDestination(
                        FlashIt.FlashBoot(
                            boot = selectedBoot,
                            lkm = selectedLkm,
                            targetKmi = "",
                            ota = isOta,
                            partition = "boot",
                            allowShell = allowShell,
                            enableAdb = enableAdb,
                            blockModules = effectiveBlockModules,
                            backup = false,
                            superKey = effectiveSuperKey.ifEmpty { null },
                            signatureBypass = signatureBypass,
                            embedLkmInBoot = true,
                        )
                    )
                )
                return@onInstall
            }
            val partitionSelection = partitionsState.getOrNull(partitionSelectionIndex)
            val flashIt = if (method is InstallMethod.DownloadFile) {
                val url = method.url ?: return@onInstall
                val partition = method.partition ?: return@onInstall
                FlashIt.DownloadBoot(
                    url = url,
                    partition = partition,
                    targetKmi = targetKmi,
                    lkm = selectedLkm,
                    allowShell = allowShell,
                    enableAdb = enableAdb,
                    blockModules = effectiveBlockModules,
                    backup = forceBackup,
                    superKey = effectiveSuperKey.ifEmpty { null },
                    signatureBypass = signatureBypass,
                )
            } else FlashIt.FlashBoot(
                boot = if (method is InstallMethod.SelectFile) {
                    method.uri
                } else {
                    null
                },
                lkm = selectedLkm,
                targetKmi = targetKmi,
                ota = isOta,
                partition = partitionSelection,
                allowShell = allowShell,
                enableAdb = enableAdb,
                blockModules = effectiveBlockModules,
                backup = method is InstallMethod.SelectFile && forceBackup,
                superKey = effectiveSuperKey.ifEmpty { null },
                signatureBypass = signatureBypass
            )
            navigator.navigate(FlashScreenDestination(flashIt))
        }

    val selectKmiDialog = rememberSelectKmiDialog { kmi ->
        val method = installMethod
        if (kmi != null && method != null) {
            onInstall(method, lkmSelection, kmi)
        }
    }

    val onClickNext = onClickNext@{
        val method = installMethod
        if (method != null && !isResolvingKmi && isSuperKeyValid) {
            if (embedLkmInBoot && directKernelMethod) {
                onInstall(method, lkmSelection, "")
                return@onClickNext
            }
            isResolvingKmi = true
            loadingDialog.show()
            coroutineScope.launch {
                val kmi = try {
                    val ota = method is InstallMethod.DirectInstallToInactiveSlot
                    val bootUri = (method as? InstallMethod.SelectFile)?.uri
                    val detectedKmi = if (method is InstallMethod.DownloadFile) {
                        method.remoteKmi.orEmpty()
                    } else {
                        getTargetKmi(ota, bootUri)
                    }
                    resolveTargetKmi(
                        detectedKmi = detectedKmi,
                        supportedKmis = getSupportedKmis(),
                        customLkm = lkmSelection is LkmSelection.LkmUri,
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    null
                } finally {
                    isResolvingKmi = false
                    loadingDialog.hide()
                }

                if (kmi == null) {
                    selectKmiDialog.show()
                } else {
                    onInstall(method, lkmSelection, kmi)
                }
            }
        }
    }

    val selectLkmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == Activity.RESULT_OK) {
            it.data?.data?.let { uri ->
                val isKo = isKoFile(context, uri)
                if (isKo) {
                    lkmSelection = LkmSelection.LkmUri(uri)
                } else {
                    lkmSelection = LkmSelection.KmiNone
                    Toast.makeText(
                        context,
                        resources.getString(R.string.install_only_support_ko_file),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    val onLkmUpload = {
        selectLkmLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "application/octet-stream"
        })
    }

    val onDownload: () -> Unit = {
        val url = downloadUrl.trim()
        val parsedUrl = runCatching { url.toUri() }.getOrNull()
        if (parsedUrl?.scheme?.equals("https", ignoreCase = true) != true ||
            parsedUrl.host.isNullOrBlank()
        ) {
            Toast.makeText(context, R.string.download_dialog_msg, Toast.LENGTH_SHORT).show()
        } else {
            showDownloadDialog = false
            loadingDialog.show()
            coroutineScope.launch {
                try {
                    val probe = probeRemoteBootPartitions(url)
                    if (probe.partitions.isEmpty()) {
                        Toast.makeText(
                            context,
                            R.string.download_no_boot_partition,
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        remotePartitions = probe.partitions
                        remotePartitionSelectionIndex = 0
                        installMethod = InstallMethod.DownloadFile(
                            url = url,
                            partition = probe.partitions.first(),
                            remoteKmi = probe.kmi,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Throwable) {
                    Toast.makeText(
                        context,
                        resources.getString(
                            R.string.download_probe_failed,
                            error.message ?: error.javaClass.simpleName
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                } finally {
                    loadingDialog.hide()
                }
            }
        }
    }

    val topAppBarState = rememberTopAppBarState()
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(topAppBarState)

    if (showDownloadDialog) {
        YukiAlertDialog(
            onDismissRequest = { showDownloadDialog = false },
            title = { Text(stringResource(R.string.download_dialog_title)) },
            text = {
                OutlinedTextField(
                    value = downloadUrl,
                    onValueChange = { downloadUrl = it },
                    label = { Text(stringResource(R.string.download_dialog_msg)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = onDownload) {
                    Text(stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDownloadDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    YukiPageScaffold(
        topBar = {
            TopBar(
                onBack = { navigator.popBackStack() },
                scrollBehavior = scrollBehavior
            )
        },
    ) { innerPadding ->
        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                surface = if (isExpressiveUi) Color.Transparent else MaterialTheme.colorScheme.surface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .nestedScroll(scrollBehavior.nestedScrollConnection)
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(top = 12.dp)
            ) {
            SelectInstallMethod(
                onSelected = {
                    installMethod = it
                    hasCustomSelected = false
                },
                onDownload = {
                    downloadUrl = ""
                    showDownloadDialog = true
                },
                selectedMethod = installMethod,
            )

            // Select the target partition for direct LKM installation.
            AnimatedVisibility(
                visible = !embedLkmInBoot &&
                    (installMethod is InstallMethod.DirectInstall ||
                        installMethod is InstallMethod.DirectInstallToInactiveSlot),
                enter = fadeIn() + expandVertically(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    InstallSurface(
                        colors = getCardColors(MaterialTheme.colorScheme.surfaceVariant),
                        elevation = getCardElevation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        val isOta = installMethod is InstallMethod.DirectInstallToInactiveSlot
                        val suffix = produceState(initialValue = "", isOta) {
                            value = getSlotSuffix(isOta)
                        }.value

                        val partitions = produceState(initialValue = emptyList()) {
                            value = getAvailablePartitions()
                        }.value

                        val defaultPartition = produceState(initialValue = "") {
                            value = getDefaultPartition()
                        }.value

                        partitionsState = partitions
                        val displayPartitions = partitions.map { name ->
                            if (defaultPartition == name) "$name (default)" else name
                        }

                        val defaultIndex = partitions.indexOf(defaultPartition).takeIf { it >= 0 } ?: 0
                        if (!hasCustomSelected) partitionSelectionIndex = defaultIndex

                        SuperDropdown(
                            items = displayPartitions,
                            selectedIndex = partitionSelectionIndex,
                            title = "${stringResource(R.string.install_select_partition)} (${suffix})",
                            onSelectedIndexChange = { index ->
                                hasCustomSelected = true
                                partitionSelectionIndex = index
                            },
                            leftAction = {
                                YukiIcon(
                                    Icons.Filled.Build,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(end = 16.dp),
                                    contentDescription = null
                                )
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = installMethod is InstallMethod.DownloadFile,
                enter = fadeIn() + expandVertically(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    InstallSurface(
                        colors = getCardColors(MaterialTheme.colorScheme.surfaceVariant),
                        elevation = getCardElevation(),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        val method = installMethod as? InstallMethod.DownloadFile
                        SuperDropdown(
                            items = remotePartitions,
                            selectedIndex = remotePartitionSelectionIndex,
                            title = stringResource(R.string.install_select_partition),
                            summary = method?.url,
                            onSelectedIndexChange = { index ->
                                remotePartitionSelectionIndex = index
                                method?.let {
                                    installMethod = it.copy(
                                        partition = remotePartitions.getOrNull(index)
                                    )
                                }
                            },
                            leftAction = {
                                YukiIcon(
                                    Icons.Filled.Build,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(end = 16.dp),
                                    contentDescription = null
                                )
                            }
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                // Select a local LKM file.
                InstallSurface(
                    colors = getCardColors(MaterialTheme.colorScheme.surfaceVariant),
                    elevation = getCardElevation(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                ) {
                    ListItem(
                        content = {
                            Text(stringResource(id = R.string.install_upload_lkm_file))
                        },
                        supportingContent = {
                            (lkmSelection as? LkmSelection.LkmUri)?.let {
                                Text(
                                    stringResource(
                                        id = R.string.selected_lkm,
                                        it.uri.lastPathSegment ?: "(file)"
                                    )
                                )
                            }
                        },
                        leadingContent = {
                            YukiIcon(
                                Icons.Filled.Download,
                                contentDescription = null
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onLkmUpload() }
                    )
                }

                // SuperKey input is shared by ramdisk and ImgPatch flows.
                AnimatedVisibility(
                    visible = installMethod is InstallMethod.DirectInstall || 
                              installMethod is InstallMethod.DirectInstallToInactiveSlot ||
                              installMethod is InstallMethod.SelectFile ||
                              installMethod is InstallMethod.DownloadFile,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    InstallSurface(
                        colors = getCardColors(MaterialTheme.colorScheme.tertiaryContainer),
                        elevation = getCardElevation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(bottom = 8.dp)
                            ) {
                                YukiIcon(
                                    Icons.Default.Security,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(id = R.string.superkey_optional_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.tertiary
                                )
                            }
                            Text(
                                text = stringResource(id = R.string.superkey_optional_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(bottom = 12.dp)
                            )
                            OutlinedTextField(
                                value = if (usingSavedKey) "********" else superKey,
                                onValueChange = { newValue ->
                                    if (usingSavedKey) {
                                        // First edit drops the placeholder; the user has to
                                        // type the new key from scratch.
                                        usingSavedKey = false
                                        superKey = ""
                                        return@OutlinedTextField
                                    }
                                    superKey = newValue
                                    if (newValue.equals("transright", ignoreCase = true) && !ThemeConfig.isTransPrideUnlocked) {
                                        ThemeManager.unlockTransPride(context)
                                        ThemeConfig.currentTheme = ThemeColors.TransPride
                                        ThemeManager.saveThemeColors(context, "trans")
                                        Toast.makeText(context, "🏳️‍⚧️ Trans Rights! ✨", Toast.LENGTH_LONG).show()
                                    }
                                },
                                label = { Text(stringResource(id = R.string.superkey_input_hint)) },
                                placeholder = { Text(stringResource(id = R.string.superkey_input_placeholder)) },
                                isError = !isSuperKeyValid,
                                supportingText = if (!isSuperKeyValid) {
                                    { Text(stringResource(R.string.superkey_invalid)) }
                                } else null,
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                            
                            // Signature bypass switch
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.signature_bypass_title),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                    Text(
                                        text = stringResource(id = R.string.signature_bypass_desc),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.7f)
                                    )
                                }
                                YukiSwitch(
                                    checked = signatureBypass,
                                    onCheckedChange = { signatureBypass = it },
                                    enabled = effectiveSuperKey.isNotEmpty() && isSuperKeyValid
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = directKernelMethod && embedLkmInBoot,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    InstallSurface(
                        colors = getCardColors(MaterialTheme.colorScheme.errorContainer),
                        elevation = getCardElevation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            YukiIcon(
                                Icons.Outlined.Warning,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.install_direct_lkm_warning_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.install_direct_lkm_warning_summary),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = installMethod != null,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    InstallSurface(
                        colors = getCardColors(MaterialTheme.colorScheme.secondaryContainer),
                        elevation = getCardElevation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                YukiIcon(
                                    Icons.Default.DeveloperMode,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(id = R.string.advanced_options),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            if (directKernelMethod) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.install_direct_lkm_title),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Text(
                                            text = stringResource(R.string.install_direct_lkm_summary),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                                        )
                                    }
                                    YukiSwitch(
                                        checked = embedLkmInBoot,
                                        onCheckedChange = { embedLkmInBoot = it },
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            if (installMethod is InstallMethod.SelectFile && !embedLkmInBoot) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(id = R.string.install_force_backup),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                        Text(
                                            text = stringResource(id = R.string.install_force_backup_summary),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                                        )
                                    }
                                    YukiSwitch(
                                        checked = forceBackup,
                                        onCheckedChange = { forceBackup = it }
                                    )
                                }

                                Spacer(modifier = Modifier.height(12.dp))
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.allow_shell),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = stringResource(id = R.string.allow_shell_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                                    )
                                }
                                YukiSwitch(
                                    checked = allowShell,
                                    onCheckedChange = { allowShell = it }
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(id = R.string.enable_adb),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Text(
                                        text = stringResource(id = R.string.enable_adb_summary),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                                    )
                                }
                                YukiSwitch(
                                    checked = enableAdb,
                                    onCheckedChange = { enableAdb = it }
                                )
                            }

                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                                    value = blockModulesEnabled,
                                    role = Role.Checkbox,
                                    onValueChange = { blockModulesEnabled = it },
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.install_block_modules),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                    Text(
                                        text = stringResource(R.string.install_block_modules_warning),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                                Checkbox(checked = blockModulesEnabled, onCheckedChange = null)
                            }
                            if (blockModulesEnabled) {
                                val valid = normalizeBlockModules(blockModules) != null
                                OutlinedTextField(
                                    value = blockModules,
                                    onValueChange = {
                                        blockModulesEdited = true
                                        blockModules = it
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    label = { Text(stringResource(R.string.install_block_modules_list)) },
                                    supportingText = {
                                        Text(stringResource(
                                            if (valid) R.string.install_block_modules_summary
                                            else R.string.install_block_modules_invalid
                                        ))
                                    },
                                    isError = !valid,
                                    singleLine = true,
                                )
                            }
                        }
                    }
                }

                // 高级功能入口：未选择安装方式时显示，选择后隐藏
                AnimatedVisibility(
                    visible = installMethod == null,
                    enter = fadeIn() + expandVertically(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.install_advanced_tools),
                            style = if (isExpressiveUi) {
                                MaterialTheme.typography.labelLarge
                            } else {
                                MaterialTheme.typography.titleMedium
                            },
                            fontWeight = if (isExpressiveUi) FontWeight.Normal else null,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )

                        InstallSurface(
                            onClick = { navigator.navigate(PartitionManagerScreenDestination) },
                            colors = getCardColors(MaterialTheme.colorScheme.surfaceVariant),
                            elevation = getCardElevation(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ListItem(
                                content = {
                                    Text(stringResource(R.string.partition_manager))
                                },
                                supportingContent = {
                                    Text(stringResource(R.string.partition_manager_desc))
                                },
                                leadingContent = {
                                    YukiIcon(
                                        Icons.Filled.Folder,
                                        contentDescription = null
                                    )
                                },
                                trailingContent = {
                                    YukiIcon(
                                        Icons.AutoMirrored.Filled.NavigateNext,
                                        contentDescription = null
                                    )
                                }
                            )
                        }

                        Spacer(Modifier.height(16.dp))
                    }
                }

                Button(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = if (isExpressiveUi) 56.dp else 0.dp),
                    enabled = installMethod != null && !isResolvingKmi && isSuperKeyValid,
                    onClick = onClickNext,
                    shape = if (isExpressiveUi) {
                        MaterialTheme.shapes.extraLarge
                    } else {
                        MaterialTheme.shapes.medium
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                ) {
                    Text(
                        stringResource(id = R.string.install_next),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }

            }
            }
        }
    }
}

@Composable
private fun InstallMethodSectionSurface(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.elevatedCardColors(),
    elevation: CardElevation = CardDefaults.elevatedCardElevation(),
    content: @Composable ColumnScope.() -> Unit,
) {
    if (isExpressiveUi) {
        Column(modifier = modifier, content = content)
    } else {
        ElevatedCard(
            modifier = modifier.border(getCardBorder(), CardDefaults.elevatedShape),
            colors = colors,
            elevation = elevation,
            content = content,
        )
    }
}

@Composable
private fun InstallSurface(
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.elevatedCardColors(),
    elevation: CardElevation = CardDefaults.elevatedCardElevation(),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (isExpressiveUi) {
        YukiPanel(
            modifier = modifier
                .clip(MaterialTheme.shapes.extraLarge)
                .then(
                    if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
                ),
            content = content,
        )
    } else if (onClick != null) {
        ElevatedCard(
            onClick = onClick,
            modifier = modifier.border(getCardBorder(), CardDefaults.elevatedShape),
            colors = colors,
            elevation = elevation,
            content = content,
        )
    } else {
        ElevatedCard(
            modifier = modifier.border(getCardBorder(), CardDefaults.elevatedShape),
            colors = colors,
            elevation = elevation,
            content = content,
        )
    }
}

@Composable
private fun RebootDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (show) {
        YukiAlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(id = R.string.reboot_complete_title)) },
            text = { Text(stringResource(id = R.string.reboot_complete_msg)) },
            confirmButton = {
                TextButton(onClick = onConfirm) {
                    Text(stringResource(id = R.string.yes))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(id = R.string.no))
                }
            }
        )
    }
}

sealed class InstallMethod {
    data class SelectFile(
        val uri: Uri? = null,
        @param:StringRes override val label: Int = R.string.select_file,
        override val summary: String?
    ) : InstallMethod()

    data class DownloadFile(
        val url: String? = null,
        val partition: String? = null,
        val remoteKmi: String? = null,
        @param:StringRes override val label: Int = R.string.download_file,
        override val summary: String? = null,
    ) : InstallMethod()

    data object DirectInstall : InstallMethod() {
        override val label: Int
            get() = R.string.direct_install
    }

    data object DirectInstallToInactiveSlot : InstallMethod() {
        override val label: Int
            get() = R.string.install_inactive_slot
    }

    abstract val label: Int
    open val summary: String? = null
}

@Composable
private fun SelectInstallMethod(
    onSelected: (InstallMethod) -> Unit = {},
    onDownload: () -> Unit = {},
    selectedMethod: InstallMethod? = null,
) {
    val rootAvailable by produceState(initialValue = false) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.zying.zysu.ui.util.rootAvailable()
        }
    }
    val isAbDevice = produceState(initialValue = false) {
        value = isAbDevice()
    }.value
    val defaultPartitionName = produceState(initialValue = "boot") {
        getDefaultPartition().takeIf { it.isNotBlank() }?.let { value = it }
    }.value
    val selectFileTip = stringResource(
        id = R.string.select_file_tip, defaultPartitionName
    )
    val radioOptions = mutableListOf<InstallMethod>()
    radioOptions.add(InstallMethod.SelectFile(summary = selectFileTip))
    radioOptions.add(
        InstallMethod.DownloadFile(
            summary = stringResource(R.string.download_file_summary)
        )
    )

    if (rootAvailable) {
        radioOptions.add(InstallMethod.DirectInstall)
        if (isAbDevice) {
            radioOptions.add(InstallMethod.DirectInstallToInactiveSlot)
        }
    }

    var selectedOption by remember { mutableStateOf<InstallMethod?>(null) }

    LaunchedEffect(selectedMethod) {
        selectedOption = selectedMethod
    }

    val selectImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == Activity.RESULT_OK) {
            it.data?.data?.let { uri ->
                // This launcher only selects boot images. Its result must also work
                // after Activity recreation, when transient selection state is gone.
                val option = InstallMethod.SelectFile(uri, summary = selectFileTip)
                selectedOption = option
                onSelected(option)
            }
        }
    }

    val confirmDialog = rememberConfirmDialog(
        onConfirm = {
            selectedOption = InstallMethod.DirectInstallToInactiveSlot
            onSelected(InstallMethod.DirectInstallToInactiveSlot)
        },
        onDismiss = null
    )

    val dialogTitle = stringResource(id = android.R.string.dialog_alert_title)
    val dialogContent = stringResource(id = R.string.install_inactive_slot_warning)

    val onClick = { option: InstallMethod ->
        when (option) {
            is InstallMethod.SelectFile -> {
                selectImageLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                    type = "application/*"
                    putExtra(
                        Intent.EXTRA_MIME_TYPES,
                        arrayOf("application/octet-stream", "application/zip")
                    )
                })
            }

            is InstallMethod.DownloadFile -> onDownload()

            is InstallMethod.DirectInstall -> {
                selectedOption = option
                onSelected(option)
            }

            is InstallMethod.DirectInstallToInactiveSlot -> {
                confirmDialog.showConfirm(dialogTitle, dialogContent)
            }
        }
    }

    Column(
        modifier = Modifier.padding(horizontal = 16.dp)
    ) {
        // LKM installation and patching methods.
            InstallMethodSectionSurface(
                colors = getCardColors(MaterialTheme.colorScheme.surfaceVariant),
                elevation = getCardElevation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp)
            ) {
                MaterialTheme(
                    colorScheme = MaterialTheme.colorScheme.copy(
                        surface = if (isExpressiveUi || CardConfig.isCustomBackgroundEnabled) {
                            Color.Transparent
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    ListItem(
                        leadingContent = {
                            YukiIcon(
                                Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        content = {
                            Text(
                                stringResource(R.string.Lkm_install_methods),
                                style = if (isExpressiveUi) {
                                    MaterialTheme.typography.labelLarge
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                                fontWeight = if (isExpressiveUi) FontWeight.Normal else null,
                                color = if (isExpressiveUi) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }
                    )
                }

                Column(
                    modifier = if (isExpressiveUi) {
                        Modifier
                    } else {
                        Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = 16.dp
                        )
                    }
                ) {
                    radioOptions.forEachIndexed { index, option ->
                            val interactionSource = remember { MutableInteractionSource() }
                            val optionShape = if (isExpressiveUi) {
                                if (radioOptions.size == 1) {
                                    MaterialTheme.shapes.large
                                } else {
                                    ListItemDefaults.segmentedShapes(index, radioOptions.size).shape
                                }
                            } else {
                                MaterialTheme.shapes.medium
                            }
                            Surface(
                                color = if (option.javaClass == selectedOption?.javaClass)
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = cardAlpha)
                                else if (isExpressiveUi)
                                    MaterialTheme.colorScheme.surfaceContainer.copy(alpha = cardAlpha)
                                else
                                    MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = cardAlpha),
                                shape = optionShape,
                                border = getCardBorder(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (isExpressiveUi) {
                                            Modifier
                                                .padding(
                                                    horizontal = 6.dp,
                                                    vertical = ListItemDefaults.SegmentedGap / 2,
                                                )
                                                .defaultMinSize(minHeight = ExpressiveListGroupMinHeight)
                                        } else {
                                            Modifier.padding(vertical = 4.dp)
                                        }
                                    )
                                    .clip(optionShape)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .selectable(
                                            selected = option.javaClass == selectedOption?.javaClass,
                                            onClick = { onClick(option) },
                                            role = Role.RadioButton,
                                            indication = LocalIndication.current,
                                            interactionSource = interactionSource
                                        )
                                        .padding(vertical = 8.dp, horizontal = 12.dp)
                                ) {
                                    RadioButton(
                                        selected = option.javaClass == selectedOption?.javaClass,
                                        onClick = null,
                                        interactionSource = interactionSource,
                                        colors = RadioButtonDefaults.colors(
                                            selectedColor = MaterialTheme.colorScheme.primary,
                                            unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .padding(start = 10.dp)
                                            .weight(1f)
                                    ) {
                                        Text(
                                            text = stringResource(id = option.label),
                                            style = MaterialTheme.typography.bodyLarge
                                        )
                                        option.summary?.let {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberSelectKmiDialog(onSelected: (String?) -> Unit): DialogHandle {
    return rememberCustomDialog { dismiss ->
        val feedbackView = LocalView.current
        val supportedKmi by produceState(initialValue = emptyList()) {
            value = getSupportedKmis()
        }
        val options = supportedKmi.map { value ->
            ListOption(
                titleText = value
            )
        }

        var selection by remember { mutableStateOf<String?>(null) }

        MaterialTheme(
            colorScheme = MaterialTheme.colorScheme.copy(
                surface = MaterialTheme.colorScheme.surfaceContainerHigh
            )
        ) {
            YukiDialogTheme {
                ListDialog(state = rememberUseCaseState(visible = true, onFinishedRequest = {
                    feedbackView.performClickHapticFeedback()
                    onSelected(selection)
                }, onCloseRequest = {
                    dismiss()
                }), header = Header.Default(
                    title = stringResource(R.string.select_kmi),
                ), selection = ListSelection.Single(
                    showRadioButtons = true,
                    options = options,
                ) { _, option ->
                    feedbackView.performClickHapticFeedback()
                    selection = option.titleText
                })
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TopBar(
    onBack: () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    val title: @Composable () -> Unit = {
        YukiTopBarTitle(
            text = stringResource(R.string.install),
        )
    }
    val navigationIcon: @Composable () -> Unit = {
        IconButton(onClick = onBack) {
            YukiIcon(
                Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.back)
            )
        }
    }
    YukiTopAppBar(
        title = title,
        navigationIcon = navigationIcon,
        scrollBehavior = scrollBehavior,
    )
}

private fun isKoFile(context: Context, uri: Uri): Boolean {
    val seg = uri.lastPathSegment ?: ""
    if (seg.endsWith(".ko", ignoreCase = true)) return true

    return try {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx != -1 && cursor.moveToFirst()) {
                val name = cursor.getString(idx)
                name?.endsWith(".ko", ignoreCase = true) == true
            } else {
                false
            }
        } ?: false
    } catch (_: Throwable) {
        false
    }
}

@Preview
@Composable
fun SelectInstallPreview() {
    InstallScreen(EmptyDestinationsNavigator)
}
