package com.plong.engine.scanner.duplicates

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.coroutines.runCatchingCancellable
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionTarget
import com.plong.engine.privilege.PrivilegeEngine
import com.plong.engine.privilege.safety.DeletionSafetyGuard
import com.plong.engine.privilege.safety.GuardVerdict
import com.plong.engine.privilege.safety.MediaStoreUriClassifier
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.RandomAccessFile
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Offline exact-duplicate (3-stage SHA-256), perceptual `dHash` similarity, and Laplacian blur
 * scanner running strictly on [Dispatchers.IO] with full cancellation support (FR-27).
 */
@Singleton
class DuplicateScanner @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val deletionSafetyGuard: DeletionSafetyGuard,
    private val privilegeEngine: PrivilegeEngine,
) {

    data class ExactScanOutcome(
        val groups: List<DuplicateGroup>,
        val totalScannedCount: Int,
    )

    data class VisualScanOutcome(
        val similarGroups: List<DuplicateGroup>,
        val blurryPhotos: List<DuplicateCandidateItem>,
        val totalScannedPhotos: Int,
        val totalAvailablePhotos: Int = totalScannedPhotos,
    )

    suspend fun scanExactDuplicates(
        onProgress: (DuplicateScanProgress) -> Unit = {},
    ): ExactScanOutcome = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val mediaPermission = MediaPermissionPolicy.inspectCurrent(context)
        if (mediaPermission.isDenied) {
            return@withContext ExactScanOutcome(emptyList(), 0)
        }
        val whitelist = runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().whitelistUris
        }.getOrDefault(emptySet())

        onProgress(DuplicateScanProgress("Membaca daftar file...", 0, 0))
        val (candidates, _) = queryMediaCandidates(whitelist, imagesOnly = false)
        currentCoroutineContext().ensureActive()

        val sizeGroups = DuplicateDetectionPolicy.groupByIdenticalSize(candidates)
        val partialCandidates = sizeGroups.values.flatten()
        val totalPartial = partialCandidates.size

        if (totalPartial == 0) {
            return@withContext ExactScanOutcome(emptyList(), candidates.size)
        }

        // Stage 2: partial SHA-256 (4 KB head + 4 KB tail)
        val byPartial = mutableMapOf<String, MutableList<DuplicateCandidateItem>>()
        partialCandidates.forEachIndexed { idx, item ->
            currentCoroutineContext().ensureActive()
            if (idx % 5 == 0 || idx == totalPartial - 1) {
                onProgress(
                    DuplicateScanProgress(
                        stageLabel = "Cek hash awal/akhir",
                        processedCount = idx + 1,
                        totalCount = totalPartial,
                    ),
                )
            }
            val partialHash = readPartialHash(item) ?: return@forEachIndexed
            byPartial.getOrPut(partialHash) { mutableListOf() }.add(item)
        }

        // Stage 3: full streaming SHA-256 (64 KB buffer)
        val fullCandidates = byPartial.values.filter { it.size >= 2 }.flatten()
        val totalFull = fullCandidates.size
        val byFull = mutableMapOf<String, MutableList<DuplicateCandidateItem>>()
        val coroutineCtx = currentCoroutineContext()

        fullCandidates.forEachIndexed { idx, item ->
            coroutineCtx.ensureActive()
            val fullHash = readFullHash(item) {
                coroutineCtx.ensureActive()
            } ?: return@forEachIndexed
            byFull.getOrPut(fullHash) { mutableListOf() }.add(item)
            if (idx % 3 == 0 || idx == totalFull - 1) {
                val foundSoFar = byFull.values.count { it.size >= 2 }
                onProgress(
                    DuplicateScanProgress(
                        stageLabel = "Verifikasi SHA-256 penuh",
                        processedCount = idx + 1,
                        totalCount = totalFull,
                        foundExactGroupsCount = foundSoFar,
                    ),
                )
            }
        }

        val groups = byFull.entries
            .filter { it.value.size >= 2 }
            .map { (hash, members) ->
                val ordered = DuplicateDetectionPolicy.sortOriginalFirst(members)
                DuplicateGroup(
                    groupId = "exact_${hash.take(16)}",
                    kind = DuplicateGroupKind.EXACT,
                    items = ordered,
                    referenceItemId = ordered.first().id,
                    maxHammingDistance = 0,
                )
            }
            .sortedByDescending { it.reclaimableBytes }

        ExactScanOutcome(groups = groups, totalScannedCount = candidates.size)
    }

    suspend fun scanSimilarAndBlurryPhotos(
        scope: VisualScanScope = VisualScanScope.RECENT_300,
        onProgress: (DuplicateScanProgress) -> Unit = {},
    ): VisualScanOutcome = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val mediaPermission = MediaPermissionPolicy.inspectCurrent(context)
        if (mediaPermission.isDenied) {
            return@withContext VisualScanOutcome(emptyList(), emptyList(), 0, 0)
        }
        val whitelist = runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().whitelistUris
        }.getOrDefault(emptySet())

        onProgress(DuplicateScanProgress("Membaca daftar foto...", 0, 0))
        val (photos, totalAvailable) = queryMediaCandidates(
            latestWhitelist = whitelist,
            imagesOnly = true,
            maxItems = scope.maxPhotos,
        )
        val total = photos.size
        if (total == 0) {
            return@withContext VisualScanOutcome(emptyList(), emptyList(), 0, totalAvailable)
        }

        val analyzed = mutableListOf<DuplicateCandidateItem>()
        val blurry = mutableListOf<DuplicateCandidateItem>()
        var liveSimilarGroups = 0

        for ((index, photo) in photos.withIndex()) {
            currentCoroutineContext().ensureActive()

            val uri = runCatching { Uri.parse(photo.uriString) }.getOrNull() ?: continue
            val metrics = try {
                analyzeSinglePhoto(uri)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Throwable) {
                null
            } ?: continue

            val enriched = photo.copy(
                dHash = metrics.dHash,
                blurVariance = metrics.laplacianVariance,
            )
            analyzed.add(enriched)
            if (DuplicateDetectionPolicy.isBlurry(metrics.laplacianVariance)) {
                blurry.add(enriched)
            }

            if (index % 12 == 0 || index == total - 1) {
                liveSimilarGroups = DuplicateDetectionPolicy.groupSimilarByDHash(analyzed).size
            }
            if (index == 0 || index % 4 == 0 || index == total - 1) {
                onProgress(
                    DuplicateScanProgress(
                        stageLabel = "Menganalisis foto",
                        processedCount = index + 1,
                        totalCount = total,
                        foundSimilarGroupsCount = liveSimilarGroups,
                        foundBlurryCount = blurry.size,
                        totalAvailablePhotos = totalAvailable,
                    ),
                )
            }
        }

        val similarGroups = DuplicateDetectionPolicy.groupSimilarByDHash(analyzed)
        val sortedBlurry = blurry.sortedBy { it.blurVariance ?: Double.MAX_VALUE }

        VisualScanOutcome(
            similarGroups = similarGroups,
            blurryPhotos = sortedBlurry,
            totalScannedPhotos = total,
            totalAvailablePhotos = totalAvailable,
        )
    }

    suspend fun deletePermanentWithSafety(
        items: List<DuplicateCandidateItem>,
    ): com.plong.engine.privilege.DeletionResult = withContext(ioDispatcher) {
        val latestWhitelist = runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().whitelistUris
        }.getOrElse {
            return@withContext com.plong.engine.privilege.DeletionResult(
                deletedCount = 0,
                skippedCount = 0,
                failedCount = items.size,
                reportedBytesDeleted = 0L,
            )
        }

        val safeTargets = mutableListOf<DeletionTarget.UriTarget>()
        var blocked = 0

        for (item in items) {
            currentCoroutineContext().ensureActive()
            if (!DuplicateDetectionPolicy.isSafeCandidate(item.displayPath, item.name, latestWhitelist)) {
                blocked++
                continue
            }
            val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: continue
            val kind = MediaStoreUriClassifier.classify(
                uriString = item.uriString,
                isSafDocument = false,
                mimeType = item.mimeType,
                fileName = item.name,
            )
            val canonical = MediaStoreUriClassifier
                .toCanonicalMediaDeleteUriString(item.uriString, kind)
                ?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: uri
            val target = DeletionTarget.UriTarget(
                uri = canonical,
                expectedBytes = item.sizeBytes,
                isSafDocument = false,
                expectedName = item.name,
                expectedLastModifiedMs = item.lastModifiedEpochMs,
                displayPath = item.displayPath,
                mimeType = item.mimeType,
            )
            when (deletionSafetyGuard.evaluate(target, preloadedWhitelist = latestWhitelist)) {
                is GuardVerdict.Allowed -> safeTargets.add(target)
                is GuardVerdict.Blocked -> blocked++
                is GuardVerdict.Missing -> Unit
            }
        }

        val result = if (safeTargets.isNotEmpty()) {
            privilegeEngine.deleteTargets(safeTargets)
        } else {
            com.plong.engine.privilege.DeletionResult(0, 0, 0, 0L)
        }
        result.copy(blockedBySafetyCount = result.blockedBySafetyCount + blocked)
    }

    private suspend fun queryMediaCandidates(
        latestWhitelist: Set<String>,
        imagesOnly: Boolean,
        maxItems: Int? = null,
    ): Pair<List<DuplicateCandidateItem>, Int> {
        val collection = if (imagesOnly) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            }
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }
        }

        val projection = mutableListOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        val selection = "${MediaStore.MediaColumns.SIZE} > ?"
        val selectionArgs = arrayOf(DuplicateDetectionPolicy.MIN_DUPLICATE_SIZE_BYTES.toString())
        val sortOrder = if (imagesOnly) "${MediaStore.MediaColumns.DATE_MODIFIED} DESC" else null
        val out = mutableListOf<DuplicateCandidateItem>()
        val seenUris = HashSet<String>()
        var totalAvailable = 0

        runCatchingCancellable {
            context.contentResolver.query(collection, projection, selection, selectionArgs, sortOrder)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val modIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val widthIdx = cursor.getColumnIndex(MediaStore.MediaColumns.WIDTH)
                val heightIdx = cursor.getColumnIndex(MediaStore.MediaColumns.HEIGHT)
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else {
                    -1
                }

                var count = 0
                while (cursor.moveToNext()) {
                    if (++count % 100 == 0) {
                        currentCoroutineContext().ensureActive()
                    }
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null).orEmpty()
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    if (size <= DuplicateDetectionPolicy.MIN_DUPLICATE_SIZE_BYTES) continue

                    val relPath = (if (relIdx >= 0) cursor.getString(relIdx) else null).orEmpty()
                    val displayPath = if (relPath.isNotEmpty()) "$relPath$name" else name
                    if (!DuplicateDetectionPolicy.isSafeCandidate(displayPath, name, latestWhitelist)) continue

                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx) else null
                    val isImg = imagesOnly || mime?.startsWith("image/") == true
                    val baseUri = if (isImg) {
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    } else {
                        collection
                    }
                    val uri = ContentUris.withAppendedId(baseUri, id)
                    val uriStr = uri.toString()
                    if (!seenUris.add(uriStr)) continue
                    totalAvailable++
                    if (maxItems != null && out.size >= maxItems) continue

                    val modifiedMs = (if (modIdx >= 0) cursor.getLong(modIdx) else 0L) * 1000L
                    val width = if (widthIdx >= 0) cursor.getInt(widthIdx).coerceAtLeast(0) else 0
                    val height = if (heightIdx >= 0) cursor.getInt(heightIdx).coerceAtLeast(0) else 0

                    out.add(
                        DuplicateCandidateItem(
                            id = uriStr,
                            name = name.ifEmpty { "file_$id" },
                            uriString = uriStr,
                            displayPath = displayPath,
                            sizeBytes = size,
                            lastModifiedEpochMs = modifiedMs,
                            mimeType = mime,
                            width = width,
                            height = height,
                            isImage = isImg,
                        ),
                    )
                }
            }
        }
        return out to totalAvailable
    }

    private fun readPartialHash(item: DuplicateCandidateItem): String? {
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return null
        return try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val chunk = DuplicateDetectionPolicy.PARTIAL_HASH_CHUNK_BYTES
                val head = ByteArray(chunk)
                val tail = ByteArray(chunk)
                RandomAccessFile("/proc/self/fd/${pfd.fd}", "r").use { raf ->
                    val len = raf.length()
                    if (len <= DuplicateDetectionPolicy.MIN_DUPLICATE_SIZE_BYTES) return null
                    val headRead = raf.read(head, 0, minOf(chunk.toLong(), len).toInt()).coerceAtLeast(0)
                    val tailStart = (len - chunk).coerceAtLeast(0L)
                    raf.seek(tailStart)
                    val tailRead = raf.read(tail, 0, minOf(chunk.toLong(), len - tailStart).toInt()).coerceAtLeast(0)
                    DuplicateDetectionPolicy.computePartialSha256(
                        headBytes = head.copyOf(headRead),
                        tailBytes = tail.copyOf(tailRead),
                        totalSizeBytes = len,
                    )
                }
            }
        } catch (_: Throwable) {
            // Fallback using plain InputStream (head + skip to tail)
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val chunk = DuplicateDetectionPolicy.PARTIAL_HASH_CHUNK_BYTES
                    val head = ByteArray(chunk)
                    val headRead = stream.read(head).coerceAtLeast(0)
                    val toSkip = (item.sizeBytes - headRead - chunk).coerceAtLeast(0L)
                    if (toSkip > 0L) {
                        var skipped = 0L
                        while (skipped < toSkip) {
                            val n = stream.skip(toSkip - skipped)
                            if (n <= 0L) break
                            skipped += n
                        }
                    }
                    val tail = ByteArray(chunk)
                    val tailRead = stream.read(tail).coerceAtLeast(0)
                    DuplicateDetectionPolicy.computePartialSha256(
                        headBytes = head.copyOf(headRead),
                        tailBytes = tail.copyOf(tailRead),
                        totalSizeBytes = item.sizeBytes,
                    )
                }
            }.getOrNull()
        }
    }

    private fun readFullHash(
        item: DuplicateCandidateItem,
        onCheckCancel: () -> Unit,
    ): String? {
        val uri = runCatching { Uri.parse(item.uriString) }.getOrNull() ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                DuplicateDetectionPolicy.computeStreamingSha256(stream, onCheckCancel)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Throwable) {
            null
        }
    }

    private fun analyzeSinglePhoto(uri: Uri): PhotoMetrics? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        val origW = bounds.outWidth
        val origH = bounds.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        val maxSide = maxOf(origW, origH)
        while ((maxSide / sampleSize) > DuplicateDetectionPolicy.BLUR_MAX_DIMENSION_PX * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        val decoded = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        } ?: return null

        var blurScaled: Bitmap? = null
        var dHashScaled: Bitmap? = null
        try {
            val scale = (DuplicateDetectionPolicy.BLUR_MAX_DIMENSION_PX.toFloat() / maxOf(decoded.width, decoded.height).toFloat())
                .coerceAtMost(1f)
            val bw = (decoded.width * scale).toInt().coerceAtLeast(3)
            val bh = (decoded.height * scale).toInt().coerceAtLeast(3)
            blurScaled = if (bw != decoded.width || bh != decoded.height) {
                Bitmap.createScaledBitmap(decoded, bw, bh, true)
            } else {
                decoded
            }
            val blurGray = bitmapToGrayscale(blurScaled)
            val variance = DuplicateDetectionPolicy.computeLaplacianVariance(blurGray, blurScaled.width, blurScaled.height)

            dHashScaled = Bitmap.createScaledBitmap(
                blurScaled,
                DuplicateDetectionPolicy.DHASH_WIDTH,
                DuplicateDetectionPolicy.DHASH_HEIGHT,
                true,
            )
            val dHashGray = bitmapToGrayscale(dHashScaled)
            val dHash = DuplicateDetectionPolicy.computeDHash64(dHashGray)

            return PhotoMetrics(dHash = dHash, laplacianVariance = variance)
        } finally {
            if (dHashScaled != null && dHashScaled !== blurScaled && dHashScaled !== decoded) {
                dHashScaled.recycle()
            }
            if (blurScaled != null && blurScaled !== decoded) {
                blurScaled.recycle()
            }
            decoded.recycle()
        }
    }

    private fun bitmapToGrayscale(bitmap: Bitmap): DoubleArray {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        val gray = DoubleArray(w * h)
        for (i in pixels.indices) {
            val c = pixels[i]
            gray[i] = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
        }
        return gray
    }

    private data class PhotoMetrics(
        val dHash: Long,
        val laplacianVariance: Double,
    )
}
