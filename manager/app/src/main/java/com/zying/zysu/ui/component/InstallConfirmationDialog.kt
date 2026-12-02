package com.zying.zysu.ui.component

import com.itos.coui.switch.Switch
import com.itos.coui.shape.CouiShape
import com.itos.coui.layout.Divider
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.theme.CouiTheme
import com.zying.zysu.ui.component.compat.AppGlyph
import com.zying.zysu.ui.theme.*
import com.zying.zysu.ui.component.*
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zying.zysu.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ui.screen.partition.PartitionManagerHelper
import ui.screen.partition.formatSize
import ui.screen.partition.stageAk3Package
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.zip.ZipInputStream

enum class ZipType {
    MODULE,
    KERNEL,
    UNKNOWN,
}

data class ZipFileInfo(
    val uri: Uri,
    val type: ZipType,
    val name: String = "",
    val version: String = "",
    val versionCode: String = "",
    val author: String = "",
    val description: String = "",
    val kernelVersion: String = "",
    val supported: String = "",
    val displayName: String = "",
    val stagedPath: String = "",
    val size: Long = 0L,
    val packageSlotPolicy: String = "",
    val isAbDevice: Boolean = false,
    val currentSlot: String? = null,
    val otherSlot: String? = null,
)

data class Ak3FlashOptions(
    val targetSlot: String?,
    val useMkbootfs: Boolean,
)

object ZipFileDetector {

    fun detectZipType(context: Context, uri: Uri): ZipType {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                ZipInputStream(inputStream).use { zipStream ->
                    var hasModuleProp = false
                    var hasToolsFolder = false
                    var hasAnykernelSh = false

                    var entry = zipStream.nextEntry
                    while (entry != null) {
                        val entryName = entry.name
                            .replace('\\', '/')
                            .trimStart('/')
                            .lowercase()

                        when {
                            entryName == "module.prop" || entryName.endsWith("/module.prop") -> {
                                hasModuleProp = true
                            }

                            entryName == "tools" ||
                                entryName.startsWith("tools/") ||
                                entryName.contains("/tools/") -> {
                                hasToolsFolder = true
                            }

                            entryName == "anykernel.sh" || entryName.endsWith("/anykernel.sh") -> {
                                hasAnykernelSh = true
                            }
                        }

                        zipStream.closeEntry()
                        entry = zipStream.nextEntry
                    }

                    when {
                        hasModuleProp -> ZipType.MODULE
                        hasToolsFolder && hasAnykernelSh -> ZipType.KERNEL
                        else -> ZipType.UNKNOWN
                    }
                }
            } ?: ZipType.UNKNOWN
        } catch (_: Exception) {
            ZipType.UNKNOWN
        }
    }

    fun parseModuleInfo(context: Context, uri: Uri): ZipFileInfo {
        var zipInfo = ZipFileInfo(uri = uri, type = ZipType.MODULE)

        try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                ZipInputStream(inputStream).use { zipStream ->
                    var entry = zipStream.nextEntry
                    while (entry != null) {
                        val entryName = entry.name.replace('\\', '/').lowercase()
                        if (entryName == "module.prop" || entryName.endsWith("/module.prop")) {
                            val reader = BufferedReader(InputStreamReader(zipStream))
                            val props = mutableMapOf<String, String>()

                            var line = reader.readLine()
                            while (line != null) {
                                if ('=' in line && !line.startsWith("#")) {
                                    val parts = line.split("=", limit = 2)
                                    if (parts.size == 2) {
                                        props[parts[0].trim()] = parts[1].trim()
                                    }
                                }
                                line = reader.readLine()
                            }

                            zipInfo = zipInfo.copy(
                                name = props["name"] ?: context.getString(R.string.unknown_module),
                                version = props["version"].orEmpty(),
                                versionCode = props["versionCode"].orEmpty(),
                                author = props["author"].orEmpty(),
                                description = props["description"].orEmpty(),
                            )
                            break
                        }
                        zipStream.closeEntry()
                        entry = zipStream.nextEntry
                    }
                }
            }
        } catch (_: Exception) {
            // Keep the package recognizable even if optional metadata is malformed.
        }

        return zipInfo
    }

    private suspend fun parseKernelInfo(context: Context, uri: Uri): ZipFileInfo {
        val (displayName, cacheFile) = stageAk3Package(context, uri)
        try {
            val packageInfo = PartitionManagerHelper.inspectAk3Package(
                context,
                cacheFile.absolutePath,
            )
            val slotInfo = PartitionManagerHelper.getSlotInfo(context)
            return ZipFileInfo(
                uri = uri,
                type = ZipType.KERNEL,
                name = packageInfo.kernelName,
                supported = packageInfo.devices.joinToString(),
                displayName = displayName,
                stagedPath = cacheFile.absolutePath,
                size = cacheFile.length(),
                packageSlotPolicy = packageInfo.packageSlotPolicy.orEmpty(),
                isAbDevice = slotInfo?.isAbDevice == true,
                currentSlot = slotInfo?.currentSlot,
                otherSlot = slotInfo?.otherSlot,
            )
        } catch (error: Throwable) {
            cacheFile.delete()
            throw error
        }
    }

    suspend fun detectAndParseZipFiles(
        context: Context,
        zipUris: List<Uri>,
    ): List<ZipFileInfo> = withContext(Dispatchers.IO) {
        val detected = zipUris.mapNotNull { uri ->
            when (detectZipType(context, uri)) {
                ZipType.MODULE -> parseModuleInfo(context, uri)
                ZipType.KERNEL -> runCatching {
                    parseKernelInfo(context, uri)
                }.getOrNull()

                ZipType.UNKNOWN -> null
            }
        }
        if (detected.any { it.type == ZipType.KERNEL } &&
            (zipUris.size != 1 || detected.size != 1)
        ) {
            cleanupStagedFiles(detected)
            emptyList()
        } else {
            detected
        }
    }

    fun cleanupStagedFiles(zipFiles: List<ZipFileInfo>) {
        zipFiles.asSequence()
            .filter { it.type == ZipType.KERNEL && it.stagedPath.isNotBlank() }
            .map { File(it.stagedPath) }
            .forEach(File::delete)
    }
}

@Composable
fun InstallConfirmationDialog(
    show: Boolean,
    zipFiles: List<ZipFileInfo>,
    onConfirm: (List<ZipFileInfo>, Ak3FlashOptions?) -> Unit,
    onDismiss: () -> Unit,
) {
    var previousFiles by remember { mutableStateOf<List<ZipFileInfo>>(emptyList()) }
    if (show && zipFiles.isNotEmpty()) SideEffect { previousFiles = zipFiles }
    val displayedFiles = if (zipFiles.isNotEmpty()) zipFiles else previousFiles
    if (displayedFiles.isEmpty()) return

    val resources = LocalResources.current
    val kernelFile = displayedFiles.singleOrNull { it.type == ZipType.KERNEL }
    var useMkbootfs by rememberSaveable(kernelFile?.stagedPath) {
        mutableStateOf(false)
    }
    var selectedSlot by rememberSaveable(kernelFile?.stagedPath) {
        mutableStateOf(
            kernelFile?.currentSlot
                ?: kernelFile?.otherSlot
        )
    }
    val slotSelectionMissing = kernelFile?.isAbDevice == true && selectedSlot == null
    val slotConflict = kernelFile?.let {
        selectedSlot != null && !isSlotCompatible(
            selectedSlot = selectedSlot,
            currentSlot = it.currentSlot,
            packagePolicy = it.packageSlotPolicy,
        )
    } == true

    ModalPanel(
        visible = show && zipFiles.isNotEmpty(),
        onDismissRequest = onDismiss,
        leading = {
            Glyph(
                imageVector = if (kernelFile != null) AppGlyph.Memory else AppGlyph.Extension,
                contentDescription = null,
            )
        },
        heading = {
            AppText(
                text = if (kernelFile != null) {
                    resources.getString(R.string.partition_ak3_preflight)
                } else if (displayedFiles.size == 1) {
                    resources.getString(R.string.confirm_installation)
                } else {
                    resources.getString(R.string.confirm_multiple_installation, displayedFiles.size)
                },
            )
        },
        body = {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(displayedFiles) { zipFile ->
                    InstallItemCard(zipFile = zipFile)
                }

                kernelFile?.let { ak3 ->
                    item {
                        Ak3SlotSelector(
                            zipFile = ak3,
                            selectedSlot = selectedSlot,
                            onSelected = { selectedSlot = it },
                        )
                    }
                    item {
                        Ak3MkbootfsOption(
                            checked = useMkbootfs,
                            enabled = true,
                            onCheckedChange = { useMkbootfs = it },
                        )
                    }
                    if (slotConflict) {
                        item {
                            AppText(
                                text = resources.getString(
                                    R.string.partition_ak3_slot_conflict,
                                    ak3.packageSlotPolicy,
                                ),
                                style = ZysuType.supporting,
                                color = ZysuColors.danger,
                            )
                        }
                    }
                    item {
                        Panel(
                            border = androidx.compose.foundation.BorderStroke(1.dp, ZysuColors.danger),
                            color = ZysuColors.dangerWash,
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Glyph(
                                    imageVector = AppGlyph.Warning,
                                    contentDescription = null,
                                    tint = CouiTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp),
                                )
                                AppText(
                                    text = resources.getString(R.string.partition_ak3_trust_warning),
                                    style = ZysuType.supporting,
                                    color = CouiTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        },
        primaryActions = {
            ActionButton(
                onClick = {
                    onConfirm(
                        displayedFiles,
                        kernelFile?.let {
                            Ak3FlashOptions(
                                targetSlot = selectedSlot,
                                useMkbootfs = useMkbootfs,
                            )
                        },
                    )
                },
                enabled = !slotSelectionMissing && !slotConflict,
                fill = ZysuColors.danger,
                ink = CouiTheme.colorScheme.onAccent,
            ) {
                Glyph(
                    imageVector = if (kernelFile != null) {
                        AppGlyph.Memory
                    } else {
                        AppGlyph.GetApp
                    },
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                AppText(
                    resources.getString(
                        if (kernelFile != null) {
                            R.string.partition_ak3_flash_now
                        } else {
                            R.string.install_confirm
                        },
                    ),
                )
            }
        },
        secondaryActions = {
            ActionButton(
                variant = ActionVariant.Quiet,
                onClick = onDismiss,
            ) {
                AppText(resources.getString(android.R.string.cancel))
            }
        },
        modifier = Modifier.widthIn(min = 320.dp, max = 560.dp),
    )
}

private fun isSlotCompatible(
    selectedSlot: String?,
    currentSlot: String?,
    packagePolicy: String,
): Boolean {
    if (selectedSlot == null || currentSlot == null) return true
    return when (packagePolicy.trim().lowercase()) {
        "active" -> selectedSlot == currentSlot
        "inactive" -> selectedSlot != currentSlot
        else -> true
    }
}

@Composable
private fun Ak3SlotSelector(
    zipFile: ZipFileInfo,
    selectedSlot: String?,
    onSelected: (String) -> Unit,
) {
    val resources = LocalResources.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AppText(
            text = resources.getString(R.string.partition_ak3_target_slot),
            style = ZysuType.heading,
            color = CouiTheme.colorScheme.onSurfaceVariant,
        )
        if (!zipFile.isAbDevice) {
            InfoRow(
                label = resources.getString(R.string.partition_info_slot),
                value = "/",
            )
            return@Column
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOfNotNull(zipFile.currentSlot, zipFile.otherSlot)
                .distinct()
                .forEach { slot ->
                    ChoicePill(
                        selected = slot == selectedSlot,
                        onClick = { onSelected(slot) },
                        label = {
                            AppText(
                                if (slot == zipFile.currentSlot) {
                                    resources.getString(
                                        R.string.partition_ak3_current_slot,
                                        slot,
                                    )
                                } else {
                                    slot
                                },
                            )
                        },
                        leadingIcon = if (slot == selectedSlot) {
                            {
                                Glyph(
                                    imageVector = AppGlyph.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
        }
        zipFile.packageSlotPolicy.takeIf(String::isNotBlank)?.let { policy ->
            InfoRow(
                label = resources.getString(R.string.partition_ak3_package_slot_policy),
                value = policy,
            )
        }
    }
}

@Composable
private fun Ak3MkbootfsOption(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val resources = LocalResources.current
    val title = resources.getString(R.string.partition_ak3_use_mkbootfs)
    val summary = resources.getString(R.string.partition_ak3_use_mkbootfs_summary)

    Panel(
        onClick = { onCheckedChange(!checked) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        shape = CouiShape(20.dp),
        color = CouiTheme.colorScheme.card,
        border = androidx.compose.foundation.BorderStroke(1.dp, CouiTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AppText(
                    text = title,
                    style = ZysuType.heading,
                    fontWeight = FontWeight.Normal,
                )
                AppText(
                    text = summary,
                    style = ZysuType.supporting,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
    }
}

@Composable
fun InstallItemCard(zipFile: ZipFileInfo) {
    val resources = LocalResources.current

    val cardShape = CouiPageDefaults.shape
    Panel(
        modifier = Modifier.fillMaxWidth(),
        shape = cardShape,
        color = when (zipFile.type) {
                ZipType.MODULE -> ZysuColors.accentWash.copy(alpha = 0.3f)
                ZipType.KERNEL -> ZysuColors.successWash.copy(alpha = 0.3f)
                ZipType.UNKNOWN -> CouiTheme.colorScheme.container
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Glyph(
                    imageVector = when (zipFile.type) {
                        ZipType.MODULE -> AppGlyph.Extension
                        ZipType.KERNEL -> AppGlyph.Memory
                        ZipType.UNKNOWN -> AppGlyph.Help
                    },
                    contentDescription = null,
                    tint = when (zipFile.type) {
                        ZipType.MODULE -> CouiTheme.colorScheme.accent
                        ZipType.KERNEL -> ZysuColors.success
                        ZipType.UNKNOWN -> CouiTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        text = zipFile.name.ifEmpty {
                            when (zipFile.type) {
                                ZipType.MODULE -> resources.getString(R.string.unknown_module)
                                ZipType.KERNEL -> resources.getString(R.string.partition_unknown)
                                ZipType.UNKNOWN -> resources.getString(R.string.unknown_file)
                            }
                        },
                        style = ZysuType.heading,
                        fontWeight = FontWeight.Bold,
                        color = CouiTheme.colorScheme.onSurface,
                    )
                    AppText(
                        text = when (zipFile.type) {
                            ZipType.MODULE -> resources.getString(R.string.module_package)
                            ZipType.KERNEL -> resources.getString(R.string.partition_ak3_package)
                            ZipType.UNKNOWN -> resources.getString(R.string.unknown_package)
                        },
                        style = ZysuType.supporting,
                        color = CouiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val hasDetails = zipFile.version.isNotEmpty() ||
                zipFile.author.isNotEmpty() ||
                zipFile.description.isNotEmpty() ||
                zipFile.supported.isNotEmpty() ||
                zipFile.displayName.isNotEmpty()
            if (hasDetails) {
                Spacer(modifier = Modifier.height(12.dp))
                Divider(color = CouiTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(8.dp))

                if (zipFile.displayName.isNotEmpty()) {
                    InfoRow(
                        label = resources.getString(R.string.partition_ak3_package),
                        value = zipFile.displayName,
                    )
                    InfoRow(
                        label = resources.getString(R.string.partition_image_size),
                        value = formatSize(zipFile.size),
                    )
                }
                if (zipFile.version.isNotEmpty()) {
                    InfoRow(
                        label = resources.getString(R.string.version),
                        value = zipFile.version +
                            if (zipFile.versionCode.isNotEmpty()) {
                                " (${zipFile.versionCode})"
                            } else {
                                ""
                            },
                    )
                }
                if (zipFile.author.isNotEmpty()) {
                    InfoRow(
                        label = resources.getString(R.string.author),
                        value = zipFile.author,
                    )
                }
                if (zipFile.description.isNotEmpty() && zipFile.type == ZipType.MODULE) {
                    InfoRow(
                        label = resources.getString(R.string.description),
                        value = zipFile.description,
                    )
                }
                if (zipFile.type == ZipType.KERNEL) {
                    InfoRow(
                        label = resources.getString(R.string.partition_ak3_devices),
                        value = zipFile.supported.ifBlank {
                            resources.getString(R.string.partition_ak3_not_declared)
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        AppText(
            text = "$label:",
            style = ZysuType.supporting,
            color = CouiTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 60.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        AppText(
            text = value,
            style = ZysuType.supporting,
            color = CouiTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
