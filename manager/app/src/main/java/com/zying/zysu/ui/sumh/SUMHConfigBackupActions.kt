package com.zying.zysu.ui.sumh

import com.itos.coui.menu.CouiMenuItem
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import com.zying.zysu.ui.sumh.util.SUMHConfigBackup
import com.zying.zysu.ui.sumh.util.SUMHManager
import com.zying.zysu.ui.sumh.util.validateSUMHRestore
import com.zying.zysu.ui.sumh.util.sumhJsonEqual
import com.zying.zysu.ui.util.LocalSnackbarHost
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun SUMHConfigBackupActions(
    enabled: Boolean,
    onBusyChanged: (Boolean) -> Unit,
    onRestored: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = LocalSnackbarHost.current
    val exportDone = stringResource(R.string.sumh_backup_export_done)
    val exportFailed = stringResource(R.string.sumh_backup_export_failed)
    val importFailed = stringResource(R.string.sumh_backup_import_failed)
    var menuOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Pair<SUMHConfigBackup, SUMHManager.BackupSnapshot>?>(null) }
    var result by remember { mutableStateOf<SUMHManager.BackupRestoreResult?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        onBusyChanged(true)
        scope.launch {
            try {
                val snapshot = SUMHManager.backupSnapshot()
                val text = SUMHConfigBackup.create(snapshot.config, snapshot.hidePaths).toJson()
                withContext(Dispatchers.IO) {
                    checkNotNull(context.contentResolver.openOutputStream(uri, "wt")) {
                        "Cannot open backup destination"
                    }.bufferedWriter(Charsets.UTF_8).use { it.write(text) }
                }
                snackbar.showSnackbar(exportDone)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                snackbar.showSnackbar("$exportFailed: ${error.message.orEmpty()}")
            } finally { onBusyChanged(false) }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        onBusyChanged(true)
        scope.launch {
            try {
                val backup = withContext(Dispatchers.IO) {
                    val bytes = ByteArrayOutputStream()
                    checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val count = input.read(buffer)
                            if (count < 0) break
                            require(bytes.size() + count <= SUMHConfigBackup.MAX_BYTES) { "Backup exceeds 256 KiB" }
                            bytes.write(buffer, 0, count)
                        }
                    }
                    val text = Charsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes.toByteArray())).toString()
                    SUMHConfigBackup.parse(text)
                }
                val current = SUMHManager.backupSnapshot()
                validateSUMHRestore(backup, current.config)
                preview = backup to current
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                snackbar.showSnackbar("$importFailed: ${error.message.orEmpty()}")
            } finally { onBusyChanged(false) }
        }
    }

    GlyphButton(
        onClick = { menuOpen = true },
        enabled = enabled,
    ) {
        Glyph(
            AppGlyph.MoreVert,
            contentDescription = stringResource(R.string.sumh_backup_menu),
        )
    }
    ActionMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false },
    ) {
        add(CouiMenuItem(
            value = {
            menuOpen = false
            exportLauncher.launch("sumh-backup.json")
        },
            text = stringResource(R.string.sumh_backup_export),
        ))
        add(CouiMenuItem(
            value = {
            menuOpen = false
            importLauncher.launch(arrayOf("application/json", "text/plain"))
        },
            text = stringResource(R.string.sumh_backup_import),
        ))
    }

    preview?.let { (backup, current) ->
        val existing = current.hidePaths.toSet()
        val desired = backup.hidePaths.toSet()
        val changedFields = backup.config.keys().asSequence().filter { key ->
            !current.config.has(key) || !sumhJsonEqual(current.config.get(key), backup.config.get(key))
        }.sorted().toList()
        val addedPaths = backup.hidePaths.filterNot { it in existing }
        val removedPaths = current.hidePaths.filterNot { it in desired }
        ModalPanel(
            onDismissRequest = { preview = null },
            heading = { AppText(stringResource(R.string.sumh_backup_preview_title)) },
            body = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    AppText(stringResource(
                        R.string.sumh_backup_preview_body,
                        changedFields.size,
                        addedPaths.size,
                        removedPaths.size,
                    ) + "\n\n" + stringResource(R.string.sumh_backup_scope_note))
                    if (changedFields.isNotEmpty()) AppText("\n" + stringResource(R.string.sumh_backup_changed_fields) +
                        "\n" + changedFields.joinToString("\n"))
                    if (addedPaths.isNotEmpty()) AppText("\n" + stringResource(R.string.sumh_backup_paths_add) +
                        "\n" + addedPaths.joinToString("\n") { it.take(200) })
                    if (removedPaths.isNotEmpty()) AppText("\n" + stringResource(R.string.sumh_backup_paths_remove) +
                        "\n" + removedPaths.joinToString("\n") { it.take(200) })
                }
            },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = {
                    preview = null
                    onBusyChanged(true)
                    scope.launch {
                        try {
                            result = SUMHManager.restoreBackup(backup, current)
                            onRestored()
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            snackbar.showSnackbar("$importFailed: ${error.message.orEmpty()}")
                        } finally { onBusyChanged(false) }
                    }
                },
                ) { AppText(stringResource(R.string.sumh_backup_restore)) }
            },
            secondaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { preview = null },
                ) { AppText(stringResource(R.string.cancel)) }
            },
        )
    }
    result?.let { outcome ->
        ModalPanel(
            onDismissRequest = { result = null },
            heading = { AppText(stringResource(R.string.sumh_backup_result_title)) },
            body = {
                Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                    AppText(stringResource(
                        R.string.sumh_backup_result_body,
                        if (outcome.configPersisted) stringResource(R.string.sumh_backup_yes) else stringResource(R.string.sumh_backup_no),
                        outcome.addedPaths,
                        outcome.removedPaths,
                    ) + (if (outcome.rebootRequired) "\n" + stringResource(R.string.sumh_backup_reboot) else "") +
                        (if (outcome.runtimePending) "\n" + stringResource(R.string.sumh_backup_runtime_pending) else "") +
                        (if (outcome.errors.isNotEmpty()) "\n\n" + outcome.errors.take(8).joinToString("\n") {
                            if (it.length > 200) it.take(200) + "..." else it
                        } +
                            (if (outcome.errors.size > 8) "\n+${outcome.errors.size - 8}" else "") else ""))
                }
            },
            primaryActions = {
                ActionButton(
                    variant = ActionVariant.Quiet,
                    onClick = { result = null },
                ) { AppText(stringResource(R.string.sumh_backup_close)) }
            },
        )
    }
}
