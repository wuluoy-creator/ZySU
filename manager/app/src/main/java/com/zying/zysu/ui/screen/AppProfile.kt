package com.zying.zysu.ui.screen

import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.Divider
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import com.zying.zysu.ui.navigation.ManagerNavigator
import com.zying.zysu.ui.navigation.ManagerRoute
import android.annotation.SuppressLint
import androidx.annotation.StringRes
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.zying.zysu.Natives
import com.zying.zysu.R
import com.zying.zysu.ui.component.clickHapticFeedback
import com.zying.zysu.ui.component.profile.AppProfileConfig
import com.zying.zysu.ui.component.profile.RootProfileConfig
import com.zying.zysu.ui.component.profile.TemplateConfig
import com.zying.zysu.ui.util.*
import com.zying.zysu.ui.viewmodel.SuperUserViewModel
import com.zying.zysu.ui.viewmodel.getTemplateInfoById
import kotlinx.coroutines.launch

/**
 * @author weishu
 * @date 2023/5/16.
 */
@Composable
fun AppProfileScreen(
    navigator: ManagerNavigator,
    appInfo: SuperUserViewModel.AppInfo,
) {
    val context = LocalContext.current
    val snackBarHost = LocalSnackbarHost.current
    val scope = rememberCoroutineScope()
    val viewModelStoreOwner = checkNotNull(LocalViewModelStoreOwner.current)
    val superUserViewModel = viewModel<SuperUserViewModel>(viewModelStoreOwner = viewModelStoreOwner)
    val failToUpdateAppProfile = stringResource(R.string.failed_to_update_app_profile).format(appInfo.label)
    val failToUpdateSepolicy = stringResource(R.string.failed_to_update_sepolicy).format(appInfo.label)
    val suNotAllowed = stringResource(R.string.su_not_allowed).format(appInfo.label)

    val profileKey = appInfo.profileKey
    val uidApps = SuperUserViewModel.appGroups
        .firstOrNull { it.uid == appInfo.uid }
        ?.apps
        ?: listOf(appInfo)
    val isSharedUid = uidApps.size > 1
    // Both calls cross JNI/shell, so keep them out of recomposition.
    val initialProfile = remember(profileKey, appInfo.uid) {
        Natives.getAppProfile(profileKey, appInfo.uid).also { p ->
            if (p.allowSu) p.rules = getSepolicy(profileKey)
        }
    }
    var profile by rememberSaveable {
        mutableStateOf(initialProfile)
    }

    Page(
        topBar = {
            TopBar(
                title = if (isSharedUid) "UID ${appInfo.uid}" else appInfo.label,
                onBack = dropUnlessResumed { navigator.popBackStack() },
                )
        },
    ) { paddingValues ->
        AppProfileInner(
            modifier = Modifier

                .verticalScroll(rememberScrollState())
                .padding(paddingValues),
            packageName = appInfo.packageName,
            appLabel = appInfo.label,
            uid = appInfo.uid,
            uidApps = uidApps,
            appIcon = {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(appInfo.packageInfo).crossfade(true).build(),
                    contentDescription = appInfo.label,
                    modifier = Modifier
                        .padding(4.dp)
                        .width(48.dp)
                        .height(48.dp)
                )
            },
            profile = profile,
            onViewTemplate = {
                getTemplateInfoById(it)?.let { info ->
                    navigator.navigate(ManagerRoute.TemplateEditor(info))
                }
            },
            onManageTemplate = {
                navigator.navigate(ManagerRoute.Templates)
            },
            onProfileChange = {
                scope.launch {
                    if (it.allowSu) {
                        // sync with allowlist.c - forbid_system_uid
                        if (appInfo.uid < 2000 && appInfo.uid != 1000) {
                            snackBarHost.showSnackbar(suNotAllowed)
                            return@launch
                        }
                        if (!it.rootUseDefault && it.rules.isNotEmpty() && !setSepolicy(profileKey, it.rules)) {
                            snackBarHost.showSnackbar(failToUpdateSepolicy)
                            return@launch
                        }
                    }
                    if (!Natives.setAppProfile(it)) {
                        snackBarHost.showSnackbar(failToUpdateAppProfile.format(appInfo.uid))
                    } else {
                        profile = it
                        superUserViewModel.updateUidProfileLocally(appInfo.uid, it)
                        scope.launch {
                            superUserViewModel.refreshAppConfigurations()
                        }
                    }
                }
            },
        )
    }
}

@Composable
private fun AppProfileInner(
    modifier: Modifier = Modifier,
    packageName: String,
    appLabel: String,
    uid: Int,
    uidApps: List<SuperUserViewModel.AppInfo>,
    appIcon: @Composable () -> Unit,
    profile: Natives.Profile,
    onViewTemplate: (id: String) -> Unit = {},
    onManageTemplate: () -> Unit = {},
    onProfileChange: (Natives.Profile) -> Unit,
) {
    val isRootGranted = profile.allowSu
    val cardColors = CouiTheme.colorScheme.card

    Column(modifier = modifier) {
        Panel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = CouiShape(16.dp),
            color = cardColors,
        ) {
            if (uidApps.size > 1) {
                DetailRow(
                    headlineContent = {
                        AppText(
                            text = "UID $uid",
                            style = ZysuType.heading
                        )
                    },
                    supportingContent = {
                        AppText(
                            text = stringResource(R.string.group_contains_apps, uidApps.size),
                            style = ZysuType.supporting,
                            color = CouiTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    leadingContent = {
                        Glyph(
                            imageVector = AppGlyph.Android,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                        )
                    },
                )
            } else {
                AppMenuBox(packageName) {
                    DetailRow(
                        headlineContent = {
                            AppText(
                                text = appLabel,
                                style = ZysuType.heading
                            )
                        },
                        supportingContent = {
                            AppText(
                                text = packageName,
                                style = ZysuType.supporting,
                                color = CouiTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingContent = appIcon,
                    )
                }
            }
        }

        Panel(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            shape = CouiShape(16.dp),
            color = cardColors,
        ) {
            ToggleRow(
                icon = AppGlyph.Security,
                title = stringResource(id = R.string.superuser),
                checked = isRootGranted,
                onCheckedChange = { onProfileChange(profile.copy(allowSu = it)) },
            )
        }

        Crossfade(
            targetState = isRootGranted,
            label = "RootAccess"
        ) { current ->
            Column(
                modifier = Modifier.padding(bottom = 6.dp + 48.dp + 6.dp /* SnackBar height */)
            ) {
                if (current) {
                    val initialMode = if (profile.rootUseDefault) {
                        Mode.Default
                    } else if (profile.rootTemplate != null) {
                        Mode.Template
                    } else {
                        Mode.Custom
                    }
                    var mode by rememberSaveable {
                        mutableStateOf(initialMode)
                    }

                    Panel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = CouiShape(16.dp),
                        color = cardColors,
                    ) {
                        ProfileBox(mode, true) {
                            // template mode shouldn't change profile here!
                            if (it == Mode.Default || it == Mode.Custom) {
                                onProfileChange(
                                    profile.copy(
                                        rootUseDefault = it == Mode.Default,
                                        rootTemplate = null
                                    )
                                )
                            }
                            mode = it
                        }
                    }

                    AnimatedVisibility(
                        visible = mode != Mode.Default,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Panel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = CouiShape(16.dp),
                            color = cardColors,
                        ) {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                Crossfade(
                                    targetState = mode,
                                    label = "ProfileMode"
                                ) { currentMode ->
                                    when (currentMode) {
                                        Mode.Template -> {
                                            TemplateConfig(
                                                profile = profile,
                                                onViewTemplate = onViewTemplate,
                                                onManageTemplate = onManageTemplate,
                                                onProfileChange = onProfileChange
                                            )
                                        }

                                        Mode.Custom -> {
                                            RootProfileConfig(
                                                fixedName = true,
                                                profile = profile,
                                                onProfileChange = onProfileChange
                                            )
                                        }

                                        else -> {}
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val mode = if (profile.nonRootUseDefault) Mode.Default else Mode.Custom

                    Panel(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        shape = CouiShape(16.dp),
                        color = cardColors,
                    ) {
                        ProfileBox(mode, false) {
                            onProfileChange(profile.copy(nonRootUseDefault = (it == Mode.Default)))
                        }
                    }

                    AnimatedVisibility(
                        visible = mode == Mode.Custom,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Panel(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            shape = CouiShape(16.dp),
                            color = cardColors,
                        ) {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                AppProfileConfig(
                                    fixedName = true,
                                    profile = profile,
                                    enabled = mode == Mode.Custom,
                                    onProfileChange = onProfileChange
                                )
                            }
                        }
                    }
                }

                if (uidApps.size > 1) {
                    SharedUidAppsCard(
                        apps = uidApps,
                        cardColors = cardColors,
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedUidAppsCard(
    apps: List<SuperUserViewModel.AppInfo>,
    cardColors: Color,
) {
    val context = LocalContext.current

    AppText(
        text = stringResource(R.string.group_contains_apps, apps.size),
        style = ZysuType.heading,
        fontWeight = FontWeight.Normal,
        color = CouiTheme.colorScheme.accent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    )
    apps.forEachIndexed { index, app ->
        val shape = CouiPageDefaults.shape
        DetailRow(
            modifier = Modifier
                .padding(
                    horizontal = 16.dp,
                    vertical = 0.dp / 2,
                )
                .clip(shape)

                .background(
                    CouiTheme.colorScheme.card
                ),
            container = Color.Transparent,
            headlineContent = {
                AppText(
                    text = app.label,
                    fontWeight = FontWeight.Normal,
                    maxLines = Int.MAX_VALUE,
                )
            },
            supportingContent = {
                AppText(
                    text = app.packageName,
                    maxLines = Int.MAX_VALUE,
                )
            },
            leadingContent = {
                AsyncImage(
                    model = ImageRequest.Builder(context)
                        .data(app.packageInfo)
                        .crossfade(true)
                        .build(),
                    contentDescription = app.label,
                    modifier = Modifier.size(40.dp),
                )
            },
        )
    }
}

private enum class Mode(@param:StringRes private val res: Int) {
    Default(R.string.profile_default), Template(R.string.profile_template), Custom(R.string.profile_custom);

    val text: String
        @Composable get() = stringResource(res)
}

@Composable
private fun TopBar(
    title: String,
    onBack: () -> Unit,

) {
    val titleContent: @Composable () -> Unit = {
        PageTitle(
            text = title,
        )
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
        title = titleContent,
        navigationIcon = navigationIcon,
    )
}

@Composable
private fun ProfileBox(
    mode: Mode,
    hasTemplate: Boolean,
    onModeChange: (Mode) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 8.dp)) {
        DetailRow(
            headlineContent = {
                AppText(
                    text = stringResource(R.string.profile),
                    style = ZysuType.heading
                )
            },
            supportingContent = {
                AppText(
                    text = mode.text,
                    style = ZysuType.supporting,
                )
            },
            leadingContent = {
                Glyph(
                    imageVector = AppGlyph.AdminPanelSettings,
                    contentDescription = null,
                )
            },
        )

        Divider()

        DetailRow(
            headlineContent = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                ) {
                    ChoicePill(
                        selected = mode == Mode.Default,
                        onClick = { onModeChange(Mode.Default) },
                        label = {
                            AppText(
                                text = stringResource(R.string.profile_default),
                                style = ZysuType.supporting
                            )
                        },
                    )

                    if (hasTemplate) {
                        ChoicePill(
                            selected = mode == Mode.Template,
                            onClick = { onModeChange(Mode.Template) },
                            label = {
                                AppText(
                                    text = stringResource(R.string.profile_template),
                                    style = ZysuType.supporting
                                )
                            },
                        )
                    }

                    ChoicePill(
                        selected = mode == Mode.Custom,
                        onClick = { onModeChange(Mode.Custom) },
                        label = {
                            AppText(
                                text = stringResource(R.string.profile_custom),
                                style = ZysuType.supporting
                            )
                        },
                    )
                }
            },
        )
    }
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
private fun AppMenuBox(
    packageName: String,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var touchPoint: Offset by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        touchPoint = it
                        expanded = true
                    }
                )
            }
    ) {
        content()

        val (offsetX, offsetY) = with(density) {
            (touchPoint.x.toDp()) to (-touchPoint.y.toDp())
        }

        ActionMenu(
            expanded = expanded,
            modifier = Modifier.clickHapticFeedback(),
            offset = DpOffset(offsetX, offsetY),
            onDismissRequest = {
                expanded = false
            },
        ) {
            add(CouiMenuItem(value = {
                    expanded = false
                    launchApp(packageName)
                }, text = stringResource(id = R.string.launch_app)))

            add(CouiMenuItem(value = {
                    expanded = false
                    forceStopApp(packageName)
                }, text = stringResource(id = R.string.force_stop_app)))

            add(CouiMenuItem(value = {
                    expanded = false
                    restartApp(packageName)
                }, text = stringResource(id = R.string.restart_app)))
        }
    }
}
