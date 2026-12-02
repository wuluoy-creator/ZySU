package ui.screen.ramdisk

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.InputStream

@JvmInline
internal value class EntryId(val value: String)

internal enum class FileEntryType {
    REGULAR_FILE, DIRECTORY, SYMBOLIC_LINK, BLOCK_DEVICE, CHARACTER_DEVICE, FIFO, SOCKET, UNKNOWN,
}

internal data class UnixMetadata(
    val permissions: Int,
    val uid: Long,
    val gid: Long,
    val inode: Long,
    val hardLinkCount: Long,
    val deviceMajor: Long,
    val deviceMinor: Long,
)

internal data class UnixMetadataPatch(val permissions: Int?, val uid: Long?, val gid: Long?)

internal data class FileEntry(
    val id: EntryId,
    val parentId: EntryId?,
    val name: String,
    val type: FileEntryType,
    val size: Long?,
    val modifiedAtMillis: Long?,
    val mimeType: String?,
    val unixMetadata: UnixMetadata,
    val linkTarget: String?,
)

internal fun interface FileContentSource {
    fun openStream(): InputStream
}

internal enum class TextFileEncoding(val charsetName: String, val displayName: String = charsetName) {
    UTF_8("UTF-8"), UTF_8_BOM("UTF-8", "UTF-8 BOM"),
    UTF_16_BE("UTF-16BE"), UTF_16_LE("UTF-16LE"),
    UTF_32_BE("UTF-32BE"), UTF_32_LE("UTF-32LE"),
    ASCII("US-ASCII"), ISO_8859_1("ISO-8859-1"), WINDOWS_1252("windows-1252"),
    GB18030("GB18030"), BIG5("Big5"), SHIFT_JIS("Shift_JIS"), EUC_KR("EUC-KR"),
}

internal data class RamdiskSaveRequest(val text: String, val encoding: TextFileEncoding)

internal class RamdiskEditorState(initialText: String, initialEncoding: TextFileEncoding) {
    var text by mutableStateOf(initialText)
    var encoding by mutableStateOf(initialEncoding)
    private var original by mutableStateOf(RamdiskSaveRequest(initialText, initialEncoding))
    val hasUnsavedChanges get() = createSaveRequest() != original

    fun createSaveRequest() = RamdiskSaveRequest(text, encoding)

    fun markSaved() {
        original = createSaveRequest()
    }

    fun replaceDocument(text: String, encoding: TextFileEncoding) {
        this.text = text
        this.encoding = encoding
        markSaved()
    }
}
