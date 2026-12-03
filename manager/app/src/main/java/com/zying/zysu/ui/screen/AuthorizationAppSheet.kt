package com.zying.zysu.ui.screen

import com.itos.coui.shape.CouiShape
import com.itos.coui.theme.LocalCouiContentColor
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.net.Uri
import android.os.Process
import android.os.UserHandle
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.zying.zysu.R
import com.zying.zysu.Natives
import com.zying.zysu.ui.viewmodel.SuperUserViewModel
import com.zying.zysu.ui.viewmodel.AuthorizationPermissions

/**
 * Shows the permission state and app-management actions for one UID group.
 *
 * This sheet deliberately has no permission side effects of its own. Every
 * change is sent through [onPermissionChange] so the owning screen can apply
 * it, show errors and refresh the app list in one place.
 */
@Composable
fun AuthorizationAppSheet(
    group: SuperUserViewModel.AppGroup,
    busy: Boolean,
    onDismiss: () -> Unit,
    onEditProfile: (SuperUserViewModel.AppInfo) -> Unit,
    onPermissionChange: (allowSu: Boolean, umountModules: Boolean?) -> Unit,
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val mainApp = group.mainApp
    val isGranted = group.allowSu
    val canUmountModules = AuthorizationPermissions.canConfigureModuleUnmount(group.uid)
    val umountModules = remember(group.uid, group.profile) {
        Natives.uidShouldUmount(group.uid)
    }

    AppSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    text = stringResource(R.string.auth_app_title),
                    modifier = Modifier.weight(1f),
                    style = ZysuType.pageTitle,
                )
                GlyphButton(onClick = onDismiss) {
                    Glyph(
                        AppGlyph.Close,
                        stringResource(R.string.auth_app_close),
                    )
                }
            }
            AppIdentityCard(
                app = mainApp,
                uid = group.uid,
                isGranted = isGranted,
                onCopyPackage = { copyPackageName(context, mainApp.packageName) },
            )

            if (group.apps.size > 1) {
                SharedUidWarning()
            }

            Panel(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                color = CouiTheme.colorScheme.card,
                border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
            ) {
                Column {
                    ToggleRow(
                        icon = AppGlyph.FolderDelete,
                        title = stringResource(R.string.auth_app_umount_modules),
                        summary = stringResource(
                            if (!canUmountModules) R.string.auth_app_umount_unavailable
                            else if (isGranted) R.string.auth_app_umount_revokes_root
                            else R.string.auth_app_umount_summary,
                        ),
                        checked = umountModules,
                        enabled = !busy && canUmountModules,
                        onCheckedChange = { checked ->
                            // Module isolation is available to non-root apps.
                            onPermissionChange(false, checked)
                        },
                    )
                }
            }

            ActionButton(
                onClick = { onPermissionChange(!isGranted, null) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                fill = ZysuColors.danger,
                ink = CouiTheme.colorScheme.onAccent,
            ) {
                if (busy) {
                    ActivityIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = LocalCouiContentColor.current,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                AppText(
                    text = stringResource(
                        if (busy) R.string.auth_app_busy
                        else if (isGranted) R.string.auth_app_revoke_root
                        else R.string.auth_app_grant_root,
                    ),
                )
            }

            ActionButton(
                variant = ActionVariant.Outline,
                onClick = { onEditProfile(mainApp) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Glyph(
                    AppGlyph.Edit,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                AppText(stringResource(R.string.auth_app_edit_profile))
            }

            ActionButton(
                variant = ActionVariant.Outline,
                onClick = { openApplicationDetails(context, mainApp) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Glyph(
                    AppGlyph.Info,
                    contentDescription = null,
                )
                Spacer(Modifier.width(8.dp))
                AppText(stringResource(R.string.auth_app_system_info))
            }

            if (group.apps.size > 1) {
                SharedAppsCard(apps = group.apps)
            }
        }
    }
}

@Composable
private fun AppIdentityCard(
    app: SuperUserViewModel.AppInfo,
    uid: Int,
    isGranted: Boolean,
    onCopyPackage: () -> Unit,
) {
    Panel(
        modifier = Modifier.fillMaxWidth(),
        color = CouiTheme.colorScheme.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            DetailRow(
                container = Color.Transparent,
                leadingContent = {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(app.packageInfo)
                            .crossfade(true)
                            .build(),
                        contentDescription = null,
                        modifier = Modifier.size(52.dp),
                    )
                },
                headlineContent = {
                    AppText(
                        app.label,
                        style = ZysuType.pageTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                supportingContent = {
                    AppText(
                        app.packageName,
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                AuthStatusChip(isGranted = isGranted)
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppText(
                    text = stringResource(R.string.auth_app_uid, uid),
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                GlyphButton(onClick = onCopyPackage) {
                    Glyph(
                        imageVector = AppGlyph.ContentCopy,
                        contentDescription = stringResource(R.string.auth_app_copy_package),
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthStatusChip(isGranted: Boolean) {
    SurfaceBox(
        shape = CouiShape(12.dp),
        color = if (isGranted) ZysuColors.accentWash
            else CouiTheme.colorScheme.container,
        contentColor = if (isGranted) CouiTheme.colorScheme.onSurface
            else CouiTheme.colorScheme.onSurfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(
                imageVector = AppGlyph.Security,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
            )
            AppText(
                stringResource(
                    if (isGranted) R.string.auth_app_status_granted
                    else R.string.auth_app_status_denied,
                ),
                style = ZysuType.caption,
            )
        }
    }
}

@Composable
private fun SharedUidWarning() {
    Panel(
        modifier = Modifier.fillMaxWidth(),
        color = ZysuColors.successWash,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Glyph(
                AppGlyph.Warning,
                contentDescription = null,
                tint = CouiTheme.colorScheme.onSurface,
            )
            AppText(
                text = stringResource(R.string.auth_app_shared_uid_warning),
                style = ZysuType.supporting,
                color = CouiTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SharedAppsCard(
    apps: List<SuperUserViewModel.AppInfo>,
) {
    val context = LocalContext.current
    Panel(
        modifier = Modifier.fillMaxWidth(),
        color = CouiTheme.colorScheme.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
    ) {
        Column {
            AppText(
                text = stringResource(R.string.auth_app_shared_apps),
                style = ZysuType.heading,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
            )
            apps.forEach { app ->
                DetailRow(
                    container = Color.Transparent,
                    leadingContent = {
                        AsyncImage(
                            model = ImageRequest.Builder(LocalContext.current).data(app.packageInfo).build(),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                        )
                    },
                    headlineContent = {
                        AppText(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    supportingContent = {
                        AppText(app.packageName, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    },
                    trailingContent = {
                        Column {
                            GlyphButton(onClick = { openApplicationDetails(context, app) }) {
                                Glyph(
                                    AppGlyph.Info,
                                    contentDescription = stringResource(R.string.auth_app_system_info_for_app, app.label),
                                )
                            }
                            GlyphButton(onClick = { copyPackageName(context, app.packageName) }) {
                                Glyph(
                                    AppGlyph.ContentCopy,
                                    contentDescription = stringResource(R.string.auth_app_copy_package_for_app, app.label),
                                )
                            }
                        }
                    },
                )
            }
        }
    }
}

private fun copyPackageName(context: Context, packageName: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(packageName, packageName))
    Toast.makeText(context, context.getString(R.string.auth_app_copy_done), Toast.LENGTH_SHORT).show()
}

private fun openApplicationDetails(context: Context, app: SuperUserViewModel.AppInfo) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", app.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        val user = UserHandle.getUserHandleForUid(app.uid)
        if (user == Process.myUserHandle()) {
            context.startActivity(intent)
        } else {
            // The package can also be installed for the current user. Ask the
            // launcher API for this exact profile, never fall back to opening
            // the same package in the wrong user's settings.
            val launcherApps = context.getSystemService(LauncherApps::class.java)
            if (launcherApps == null) {
                Toast.makeText(context, R.string.auth_app_system_info_unavailable, Toast.LENGTH_SHORT).show()
                return
            }
            launcherApps.startAppDetailsActivity(
                ComponentName(app.packageName, ""), user, null, null,
            )
        }
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.auth_app_system_info_unavailable, Toast.LENGTH_SHORT).show()
    } catch (_: SecurityException) {
        Toast.makeText(context, R.string.auth_app_system_info_unavailable, Toast.LENGTH_SHORT).show()
    } catch (_: IllegalArgumentException) {
        Toast.makeText(context, R.string.auth_app_system_info_unavailable, Toast.LENGTH_SHORT).show()
    }
}
