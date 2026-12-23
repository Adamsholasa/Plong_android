package com.plong.engine.privilege

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import com.plong.core.common.coroutines.IoDispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default Play-Store-compliant [PrivilegeEngine] using MediaStore, SAF,
 * app-private cache cleanup, and system App Info intents (FR-05).
 */
@Singleton
class StandardEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) : PrivilegeEngine {

    override val mode: PrivilegeMode = PrivilegeMode.STANDARD

    override val activeModeFlow: Flow<PrivilegeMode> = flowOf(PrivilegeMode.STANDARD)

    override suspend fun isAvailable(): Boolean = true

    override suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult =
        withContext(ioDispatcher) {
            var deletedCount = 0
            var skippedCount = 0
            var failedCount = 0
            var reportedBytesDeleted = 0L
            val confirmationUris = mutableListOf<Uri>()

            for (target in targets) {
                ensureActive()
                when (target) {
                    is DeletionTarget.FileTarget -> {
                        val file = File(target.absolutePath)
                        if (!file.exists()) {
                            // Already removed by another app — skip cleanly (FR-20).
                            skippedCount++
                            continue
                        }
                        val actualLength = if (file.isFile) file.length() else target.expectedBytes
                        val deleted = runCatching {
                            if (file.isDirectory) file.delete() else file.delete()
                        }.getOrDefault(false)
                        if (deleted) {
                            deletedCount++
                            reportedBytesDeleted += actualLength.coerceAtLeast(0L)
                        } else {
                            failedCount++
                        }
                    }

                    is DeletionTarget.UriTarget -> {
                        if (target.isSafDocument || DocumentsContract.isDocumentUri(context, target.uri)) {
                            val doc = DocumentFile.fromSingleUri(context, target.uri)
                            if (doc == null || !doc.exists()) {
                                skippedCount++
                                continue
                            }
                            val size = doc.length().takeIf { it > 0L } ?: target.expectedBytes
                            val deleted = runCatching {
                                DocumentsContract.deleteDocument(context.contentResolver, target.uri)
                            }.getOrElse {
                                runCatching { doc.delete() }.getOrDefault(false)
                            }
                            if (deleted) {
                                deletedCount++
                                reportedBytesDeleted += size.coerceAtLeast(0L)
                            } else {
                                failedCount++
                            }
                        } else {
                            try {
                                val rows = context.contentResolver.delete(target.uri, null, null)
                                if (rows > 0) {
                                    deletedCount++
                                    reportedBytesDeleted += target.expectedBytes.coerceAtLeast(0L)
                                } else {
                                    // Item already removed externally (FR-20).
                                    skippedCount++
                                }
                            } catch (_: SecurityException) {
                                // Android 10+ scoped storage requires explicit user delete dialog.
                                confirmationUris += target.uri
                            } catch (_: Exception) {
                                failedCount++
                            }
                        }
                    }
                }
            }

            DeletionResult(
                deletedCount = deletedCount,
                skippedCount = skippedCount,
                failedCount = failedCount,
                reportedBytesDeleted = reportedBytesDeleted,
                requiresUserConfirmationUris = confirmationUris,
            )
        }

    override suspend fun trimAppCaches(targetBytes: Long): CacheTrimResult =
        withContext(ioDispatcher) {
            var freedBytes = 0L
            val cacheDirs = buildList {
                context.cacheDir?.let(::add)
                context.externalCacheDir?.let(::add)
            }
            for (dir in cacheDirs) {
                ensureActive()
                freedBytes += deleteChildrenRecursively(dir)
            }

            val storageSettingsIntent = Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            CacheTrimResult(
                engineMode = PrivilegeMode.STANDARD,
                bytesFreed = freedBytes,
                requiresManualAppInfo = true,
                manualSettingsIntent = storageSettingsIntent,
                summaryNote = "Cache internal Plong dibersihkan; cache aplikasi lain dapat dibersihkan via Info Aplikasi pada Mode Standar.",
            )
        }

    override suspend fun forceStopPackage(packageName: String): ForceStopResult {
        return ForceStopResult(
            packageName = packageName,
            engineMode = PrivilegeMode.STANDARD,
            executedAutomatically = false,
            fallbackAppInfoIntent = createAppInfoIntent(packageName),
        )
    }

    override fun createAppInfoIntent(packageName: String): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    override fun createSafTreeIntent(initialRelativePath: String?): Intent {
        return Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
            if (!initialRelativePath.isNullOrBlank() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val encodedPath = Uri.encode(initialRelativePath.trim('/'))
                val initialUri = Uri.parse(
                    "content://com.android.externalstorage.documents/document/primary%3A$encodedPath",
                )
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, initialUri)
            }
        }
    }

    private fun deleteChildrenRecursively(directory: File): Long {
        if (!directory.exists() || !directory.isDirectory) return 0L
        var freed = 0L
        val children = directory.listFiles() ?: return 0L
        for (child in children) {
            if (child.isDirectory) {
                freed += deleteChildrenRecursively(child)
                runCatching { child.delete() }
            } else {
                val length = child.length()
                if (runCatching { child.delete() }.getOrDefault(false)) {
                    freed += length
                }
            }
        }
        return freed
    }
}
