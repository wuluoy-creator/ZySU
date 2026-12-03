package com.zying.zysu.ui.theme

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

internal enum class ArtworkImportResult { Success, TooLarge, InvalidImage, Failed }

/** Keep the original image, with bounded validation and atomic replacement in app storage. */
internal class ArtworkFiles(
    private val preferenceName: String,
    private val folderName: String,
    private val resetOnImport: SharedPreferences.Editor.() -> Unit = {},
) {
    private val writes = Mutex()
    private val ownedName = Regex("artwork-[a-f0-9-]+\\.img")

    fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)

    private fun directory(context: Context) = File(context.filesDir, folderName)

    fun file(context: Context, values: Map<String, *> = preferences(context).all): File? =
        (values["filename"] as? String)?.takeIf(ownedName::matches)
            ?.let { File(directory(context), it) }?.takeIf { it.isFile }

    private fun restore(preferences: SharedPreferences, previous: Map<String, *>) {
        preferences.edit(commit = true) {
            clear()
            previous.forEach { (key, value) ->
                when (value) {
                    is String -> putString(key, value)
                    is Float -> putFloat(key, value)
                    is Boolean -> putBoolean(key, value)
                }
            }
        }
    }

    suspend fun import(context: Context, uri: Uri): ArtworkImportResult = writes.withLock {
        withContext(Dispatchers.IO) { importImage(context, uri) }
    }

    @SuppressLint("UseKtx")
    private suspend fun importImage(context: Context, uri: Uri): ArtworkImportResult {
        val folder = directory(context)
        var pending: File? = null
        var destination: File? = null
        var saved = false
        return try {
            if (!folder.isDirectory && !folder.mkdirs()) return ArtworkImportResult.Failed
            val staged = File.createTempFile("pending-", ".img", folder)
            pending = staged
            context.contentResolver.openInputStream(uri)?.use { input ->
                staged.outputStream().use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_BYTES) return ArtworkImportResult.TooLarge
                        output.write(buffer, 0, count)
                    }
                }
            } ?: return ArtworkImportResult.Failed
            try {
                // Decode bounded bytes without retaining a platform file descriptor across publication.
                ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(staged.readBytes()))) { decoder, info, _ ->
                    val width = info.size.width
                    val height = info.size.height
                    require(width > 0 && height > 0 && width <= 32768 && height <= 32768)
                    val ratio = 2048f / max(width, height).coerceAtLeast(2048)
                    decoder.setTargetSize((width * ratio).roundToInt().coerceAtLeast(1), (height * ratio).roundToInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }.recycle()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.w("ArtworkFiles", "Imported image could not be decoded", error)
                return ArtworkImportResult.InvalidImage
            }
            coroutineContext.ensureActive()
            val oldFile = file(context)
            val prefs = preferences(context)
            val previous = prefs.all.toMap()
            val imported = File(folder, "artwork-${UUID.randomUUID()}.img")
            destination = imported
            if (!staged.renameTo(imported)) return ArtworkImportResult.Failed
            if (!prefs.edit().putString("filename", imported.name).apply(resetOnImport).commit()) {
                // Failed disk writes still update SharedPreferences' in-memory values.
                restore(prefs, previous)
                return ArtworkImportResult.Failed
            }
            saved = true
            oldFile?.delete()
            ArtworkImportResult.Success
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            ArtworkImportResult.Failed
        } catch (_: SecurityException) {
            ArtworkImportResult.Failed
        } catch (_: Exception) {
            ArtworkImportResult.Failed
        } finally {
            pending?.delete()
            if (!saved) destination?.delete()
        }
    }

    @SuppressLint("UseKtx")
    suspend fun clear(context: Context): Boolean = writes.withLock {
        withContext(Dispatchers.IO) {
            val prefs = preferences(context)
            val previous = prefs.all
            val oldFile = file(context, previous)
            if (!prefs.edit().clear().commit()) {
                restore(prefs, previous)
                return@withContext false
            }
            oldFile?.delete()
            true
        }
    }

    private companion object {
        const val MAX_BYTES = 20 * 1024 * 1024
    }
}
