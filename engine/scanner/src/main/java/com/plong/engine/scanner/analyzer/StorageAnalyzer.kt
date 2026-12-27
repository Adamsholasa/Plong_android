package com.plong.engine.scanner.analyzer

import android.app.AppOpsManager
import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.coroutines.runCatchingCancellable
import com.plong.core.common.permission.MediaPermissionPolicy
import com.plong.core.common.storage.StorageStatsHelper
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Computes real storage usage breakdown per media category (`MediaStore` + `StatFs`) and per
 * launcher-visible app (`StorageStatsManager`, without `QUERY_ALL_PACKAGES`) on [Dispatchers.IO].
 */
@Singleton
class StorageAnalyzer @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val storageStatsHelper: StorageStatsHelper,
) {

    fun hasUsageAccess(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun createUsageAccessIntent(): Intent =
        Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    suspend fun analyze(): StorageAnalysisResult = withContext(ioDispatcher) {
        currentCoroutineContext().ensureActive()
        val storageInfo = storageStatsHelper.getInternalStorageInfo()
        val mediaPermission = MediaPermissionPolicy.inspectCurrent(context)
        val usageGranted = hasUsageAccess()

        val mediaBreakdown = if (!mediaPermission.isDenied) {
            scanMediaStoreCategories()
        } else {
            MediaBreakdown()
        }

        currentCoroutineContext().ensureActive()

        val slices = StorageAnalyzerPolicy.buildCategorySlices(
            usedBytes = storageInfo.usedBytes,
            videoBytes = mediaBreakdown.videoBytes,
            videoCount = mediaBreakdown.videoCount,
            imageBytes = mediaBreakdown.imageBytes,
            imageCount = mediaBreakdown.imageCount,
            audioBytes = mediaBreakdown.audioBytes,
            audioCount = mediaBreakdown.audioCount,
            documentBytes = mediaBreakdown.documentBytes,
            documentCount = mediaBreakdown.documentCount,
            apkBytes = mediaBreakdown.apkBytes,
            apkCount = mediaBreakdown.apkCount,
        )
        val rects = StorageAnalyzerPolicy.computeTreemapLayout(slices)

        val apps = if (usageGranted) {
            scanLauncherAppStorage()
        } else {
            emptyList()
        }

        StorageAnalysisResult(
            totalBytes = storageInfo.totalBytes,
            usedBytes = storageInfo.usedBytes,
            availableBytes = storageInfo.availableBytes,
            categories = slices,
            treemapRects = rects,
            mediaPermission = mediaPermission,
            usageAccessGranted = usageGranted,
            appEntries = apps,
            scannedAtMs = System.currentTimeMillis(),
        )
    }

    private suspend fun scanMediaStoreCategories(): MediaBreakdown {
        var videoBytes = 0L
        var videoCount = 0
        var imageBytes = 0L
        var imageCount = 0
        var audioBytes = 0L
        var audioCount = 0
        var docBytes = 0L
        var docCount = 0
        var apkBytes = 0L
        var apkCount = 0

        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Files.getContentUri("external")
        }

        val projection = mutableListOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.SIZE,
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Files.FileColumns.RELATIVE_PATH)
            }
        }.toTypedArray()

        runCatchingCancellable {
            context.contentResolver.query(collection, projection, null, null, null)?.use { cursor ->
                val mediaTypeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val nameIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
                val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                } else {
                    -1
                }

                var processed = 0
                while (cursor.moveToNext()) {
                    if (++processed % 200 == 0) {
                        currentCoroutineContext().ensureActive()
                    }
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    if (size <= 0L) continue

                    val mediaType = if (mediaTypeIdx >= 0) cursor.getInt(mediaTypeIdx) else 0
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null).orEmpty().lowercase()
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null).orEmpty().lowercase()
                    val relPath = (if (relPathIdx >= 0) cursor.getString(relPathIdx) else null).orEmpty().lowercase()

                    when {
                        name.endsWith(".apk") || mime == "application/vnd.android.package-archive" -> {
                            apkBytes += size
                            apkCount++
                        }

                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO || mime.startsWith("video/") -> {
                            videoBytes += size
                            videoCount++
                        }

                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE || mime.startsWith("image/") -> {
                            imageBytes += size
                            imageCount++
                        }

                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_AUDIO || mime.startsWith("audio/") -> {
                            audioBytes += size
                            audioCount++
                        }

                        mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_DOCUMENT ||
                            relPath.contains("download") ||
                            relPath.contains("documents") ||
                            mime.startsWith("application/") ||
                            mime.startsWith("text/") -> {
                            docBytes += size
                            docCount++
                        }
                    }
                }
            }
        }

        return MediaBreakdown(
            videoBytes = videoBytes,
            videoCount = videoCount,
            imageBytes = imageBytes,
            imageCount = imageCount,
            audioBytes = audioBytes,
            audioCount = audioCount,
            documentBytes = docBytes,
            documentCount = docCount,
            apkBytes = apkBytes,
            apkCount = apkCount,
        )
    }

    private suspend fun scanLauncherAppStorage(): List<AppStorageEntry> {
        val storageStatsManager = context.getSystemService(Context.STORAGE_STATS_SERVICE) as? StorageStatsManager
            ?: return emptyList()
        val pm = context.packageManager
        val launcherIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolvedApps = runCatchingCancellable {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    launcherIntent,
                    PackageManager.ResolveInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(launcherIntent, 0)
            }
        }.getOrDefault(emptyList())

        val userHandle = Process.myUserHandle()
        val seenPackages = HashSet<String>()
        val results = mutableListOf<AppStorageEntry>()

        for (resolveInfo in resolvedApps) {
            currentCoroutineContext().ensureActive()
            val pkg = resolveInfo.activityInfo?.packageName ?: continue
            if (!seenPackages.add(pkg)) continue

            val stats = runCatchingCancellable {
                storageStatsManager.queryStatsForPackage(
                    StorageManager.UUID_DEFAULT,
                    pkg,
                    userHandle,
                )
            }.getOrNull() ?: continue

            val label = runCatching {
                resolveInfo.loadLabel(pm).toString().takeIf { it.isNotBlank() }
            }.getOrNull() ?: pkg

            val entry = AppStorageEntry(
                packageName = pkg,
                appLabel = label,
                appBytes = stats.appBytes.coerceAtLeast(0L),
                dataBytes = stats.dataBytes.coerceAtLeast(0L),
                cacheBytes = stats.cacheBytes.coerceAtLeast(0L),
            )
            if (entry.totalBytes > 0L) {
                results.add(entry)
            }
        }

        return StorageAnalyzerPolicy.sortAppsBySize(results)
    }

    private data class MediaBreakdown(
        val videoBytes: Long = 0L,
        val videoCount: Int = 0,
        val imageBytes: Long = 0L,
        val imageCount: Int = 0,
        val audioBytes: Long = 0L,
        val audioCount: Int = 0,
        val documentBytes: Long = 0L,
        val documentCount: Int = 0,
        val apkBytes: Long = 0L,
        val apkCount: Int = 0,
    )
}
