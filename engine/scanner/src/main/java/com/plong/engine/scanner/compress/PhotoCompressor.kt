package com.plong.engine.scanner.compress

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.coroutines.runCatchingCancellable
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.WhitelistMatcher
import com.plong.core.datastore.PlongPreferencesDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline, non-destructive photo compressor (FR-28).
 *
 * Guarantees:
 * - Preserves EXIF orientation via `android.media.ExifInterface` before scaling/compressing.
 * - Downsamples safely and recycles every intermediate Bitmap immediately for 4 GB RAM phones.
 * - Refuses to save automatically if compressed bytes >= original bytes.
 * - Saves a NEW copy (`*_plong.webp` or `*_plong.jpg`) into `Pictures/Plong Compressed`; moving
 *   the original photo to System Trash (API 30+) is strictly explicit and optional.
 */
@Singleton
class PhotoCompressor @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
) {

    suspend fun scanCompressiblePhotos(): List<CompressiblePhotoItem> = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        if (MediaPermissionPolicy.inspectCurrent(context).isDenied) return@withContext emptyList()
        val whitelist = runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().whitelistUris
        }.getOrDefault(emptySet())

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }

        val projection = mutableListOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.DATE_MODIFIED,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Images.Media.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.Images.Media.SIZE} > ?"
        val selectionArgs = arrayOf(PhotoCompressPolicy.MIN_COMPRESS_PHOTO_BYTES.toString())
        val sortOrder = "${MediaStore.Images.Media.SIZE} DESC"
        val items = mutableListOf<CompressiblePhotoItem>()

        runCatchingCancellable {
            context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val wIdx = cursor.getColumnIndex(MediaStore.Images.Media.WIDTH)
                val hIdx = cursor.getColumnIndex(MediaStore.Images.Media.HEIGHT)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val modIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                } else {
                    -1
                }

                var processed = 0
                while (cursor.moveToNext()) {
                    if (++processed % 100 == 0) currentCoroutineContext().ensureActive()
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null).orEmpty()
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (size <= PhotoCompressPolicy.MIN_COMPRESS_PHOTO_BYTES) continue
                    if (!PhotoCompressPolicy.isSupportedPhotoMime(mime, name)) continue

                    val rel = (if (relIdx >= 0) cursor.getString(relIdx) else null).orEmpty()
                    val displayPath = if (rel.isNotEmpty()) "$rel$name" else name
                    if (displayPath.contains("Plong Compressed", ignoreCase = true)) continue
                    if (ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(displayPath, name)) continue
                    if (WhitelistMatcher.isWhitelisted(displayPath, whitelist)) continue

                    val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                    items.add(
                        CompressiblePhotoItem(
                            id = uri.toString(),
                            name = name.ifEmpty { "foto_$id.jpg" },
                            uriString = uri.toString(),
                            displayPath = displayPath,
                            sizeBytes = size,
                            width = if (wIdx >= 0) cursor.getInt(wIdx).coerceAtLeast(0) else 0,
                            height = if (hIdx >= 0) cursor.getInt(hIdx).coerceAtLeast(0) else 0,
                            mimeType = mime,
                            lastModifiedEpochMs = (if (modIdx >= 0) cursor.getLong(modIdx) else 0L) * 1000L,
                        ),
                    )
                }
            }
        }
        items
    }

    /**
     * Estimates compressed size accurately and returns tiny downsampled display previews
     * (max 520px, recycled immediately in `finally`) for an honest Before/After slider without
     * holding large Bitmaps in memory (FR-28 / NFR-03).
     */
    suspend fun previewCompression(
        item: CompressiblePhotoItem,
        preset: PhotoCompressionPreset,
    ): CompressionSavingsSummary? = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val encoded = encodePhotoToBytes(item, preset) ?: return@withContext null
        PhotoCompressPolicy.computeSavings(item.sizeBytes, encoded.bytes.size.toLong())
    }

    /**
     * Returns both the exact full-preset [CompressionSavingsSummary] and two tiny downsampled
     * preview byte arrays (`<= 520px`) derived from the real original and real compressed output.
     */
    suspend fun previewCompressionWithVisuals(
        item: CompressiblePhotoItem,
        preset: PhotoCompressionPreset,
        previewMaxPx: Int = 520,
    ): PhotoBeforeAfterPreview? = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return@withContext null
        val encoded = encodePhotoToBytes(item, preset) ?: return@withContext null
        val summary = PhotoCompressPolicy.computeSavings(item.sizeBytes, encoded.bytes.size.toLong())

        val origThumb = decodeOrientedThumbBytes(uri, previewMaxPx)
        val compThumb = decodeBytesThumbBytes(encoded.bytes, previewMaxPx)
        PhotoBeforeAfterPreview(
            summary = summary,
            originalThumbBytes = origThumb,
            compressedThumbBytes = compThumb,
        )
    }

    /**
     * Compresses [item] using [preset] and saves a NEW copy only when output is strictly smaller
     * than the original.
     */
    suspend fun compressAndSaveCopy(
        item: CompressiblePhotoItem,
        preset: PhotoCompressionPreset,
    ): PhotoCompressionOutcome = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val encoded = try {
            encodePhotoToBytes(item, preset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (t: Throwable) {
            return@withContext PhotoCompressionOutcome.Failed(
                originalItem = item,
                reason = t.message ?: "Gagal membaca atau memproses foto.",
            )
        } ?: return@withContext PhotoCompressionOutcome.Failed(
            originalItem = item,
            reason = "Foto tidak bisa dibuka atau format tidak didukung.",
        )

        val summary = PhotoCompressPolicy.computeSavings(
            originalBytes = item.sizeBytes,
            compressedBytes = encoded.bytes.size.toLong(),
        )
        if (!PhotoCompressPolicy.shouldAcceptCompressedOutput(item.sizeBytes, encoded.bytes.size.toLong())) {
            return@withContext PhotoCompressionOutcome.NotSmaller(
                originalItem = item,
                summary = summary,
            )
        }

        val outName = PhotoCompressPolicy.buildOutputFileName(item.name, encoded.extension)
        val savedUri = saveNewImageToMediaStore(outName, encoded.mimeType, encoded.bytes)
            ?: return@withContext PhotoCompressionOutcome.Failed(
                originalItem = item,
                reason = "Gagal menyimpan salinan foto hasil kompresi ke galeri.",
            )

        PhotoCompressionOutcome.SavedCopy(
            originalItem = item,
            savedDisplayName = outName,
            savedUriString = savedUri.toString(),
            summary = summary,
        )
    }

    private fun encodePhotoToBytes(
        item: CompressiblePhotoItem,
        preset: PhotoCompressionPreset,
    ): EncodedPhoto? {
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return null
        val orientation = readExifOrientation(uri)

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        val maxSide = maxOf(origW, origH)
        while ((maxSide / sampleSize) > preset.maxDimensionPx * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        var rotated: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            rotated = applyExifOrientation(decoded, orientation)
            val targetDims = PhotoCompressPolicy.computeScaledDimensions(
                width = rotated.width,
                height = rotated.height,
                maxDimensionPx = preset.maxDimensionPx,
            )
            scaled = if (targetDims.width != rotated.width || targetDims.height != rotated.height) {
                Bitmap.createScaledBitmap(rotated, targetDims.width, targetDims.height, true)
            } else {
                rotated
            }

            val useWebp = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
            val format = if (useWebp) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                Bitmap.CompressFormat.JPEG
            }
            val outMime = if (useWebp) "image/webp" else "image/jpeg"
            val outExt = if (useWebp) "webp" else "jpg"

            val outStream = ByteArrayOutputStream()
            val ok = scaled.compress(format, preset.quality, outStream)
            if (!ok) return null
            return EncodedPhoto(
                bytes = outStream.toByteArray(),
                mimeType = outMime,
                extension = outExt,
            )
        } finally {
            if (scaled != null && scaled !== rotated && scaled !== decoded) scaled.recycle()
            if (rotated != null && rotated !== decoded) rotated.recycle()
            decoded.recycle()
        }
    }

    private fun readExifOrientation(uri: Uri): Int {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    }

    private fun applyExifOrientation(source: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return source
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun saveNewImageToMediaStore(
        displayName: String,
        mimeType: String,
        bytes: ByteArray,
    ): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/Plong Compressed",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = context.contentResolver
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        }
        val insertedUri = resolver.insert(collection, values) ?: return null
        return try {
            resolver.openOutputStream(insertedUri)?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: throw IllegalStateException("OutputStream bernilai null")

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(insertedUri, done, null, null)
            }
            insertedUri
        } catch (_: Throwable) {
            runCatching { resolver.delete(insertedUri, null, null) }
            null
        }
    }

    private fun decodeOrientedThumbBytes(uri: Uri, maxPx: Int): ByteArray? {
        val orientation = readExifOrientation(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null
        var sample = 1
        val maxSide = maxOf(origW, origH)
        while ((maxSide / sample) > maxPx * 2) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null
        var rotated: Bitmap? = null
        var scaled: Bitmap? = null
        return try {
            rotated = applyExifOrientation(decoded, orientation)
            val dims = PhotoCompressPolicy.computeScaledDimensions(rotated.width, rotated.height, maxPx)
            scaled = if (dims.width != rotated.width || dims.height != rotated.height) {
                Bitmap.createScaledBitmap(rotated, dims.width, dims.height, true)
            } else {
                rotated
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        } finally {
            if (scaled != null && scaled !== rotated && scaled !== decoded) scaled.recycle()
            if (rotated != null && rotated !== decoded) rotated.recycle()
            decoded.recycle()
        }
    }

    private fun decodeBytesThumbBytes(sourceBytes: ByteArray, maxPx: Int): ByteArray? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, bounds)
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null
        var sample = 1
        val maxSide = maxOf(origW, origH)
        while ((maxSide / sample) > maxPx * 2) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = BitmapFactory.decodeByteArray(sourceBytes, 0, sourceBytes.size, opts) ?: return null
        var scaled: Bitmap? = null
        return try {
            val dims = PhotoCompressPolicy.computeScaledDimensions(decoded.width, decoded.height, maxPx)
            scaled = if (dims.width != decoded.width || dims.height != decoded.height) {
                Bitmap.createScaledBitmap(decoded, dims.width, dims.height, true)
            } else {
                decoded
            }
            val out = ByteArrayOutputStream()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, 92, out)
            } else {
                scaled.compress(Bitmap.CompressFormat.JPEG, 92, out)
            }
            out.toByteArray()
        } finally {
            if (scaled != null && scaled !== decoded) scaled.recycle()
            decoded.recycle()
        }
    }

    data class PhotoBeforeAfterPreview(
        val summary: CompressionSavingsSummary,
        val originalThumbBytes: ByteArray?,
        val compressedThumbBytes: ByteArray?,
    )

    private data class EncodedPhoto(
        val bytes: ByteArray,
        val mimeType: String,
        val extension: String,
    )
}
