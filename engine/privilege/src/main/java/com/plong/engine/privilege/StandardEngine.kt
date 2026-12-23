package com.plong.engine.privilege

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.documentfile.provider.DocumentFile
import com.plong.core.common.coroutines.IoDispatcher
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.safety.DeletionSafetyGuard
import com.plong.engine.privilege.safety.GuardVerdict
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Default Play-Store-compliant [PrivilegeEngine] using MediaStore, SAF,
 * app-private cache cleanup, and system App Info intents (FR-05).
 *
 * Every deletion passes through [DeletionSafetyGuard] with fresh whitelist revalidation,
 * and every force-stop passes through [ProtectedPackageRegistry].
 */
@Singleton
class StandardEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val deletionSafetyGuard: DeletionSafetyGuard,
    private val protectedPackageRegistry: ProtectedPackageRegistry,
    private val preferencesDataSource: PlongPreferencesDataSource,
) : PrivilegeEngine {

    override val mode: PrivilegeMode = PrivilegeMode.STANDARD

    override val activeModeFlow: Flow<PrivilegeMode> = flowOf(PrivilegeMode.STANDARD)

    override suspend fun isAvailable(): Boolean = true

    override suspend fun deleteTargets(targets: List<DeletionTarget>): DeletionResult =
        withContext(ioDispatcher) {
            if (targets.isEmpty()) {
                return@withContext DeletionResult(0, 0, 0, 0L)
            }

            // Fail-closed: fetch latest whitelist right before executing deletions.
            val latestWhitelist = runCatching {
                preferencesDataSource.preferencesFlow.first().whitelistUris
            }.getOrElse {
                return@withContext DeletionResult(
                    deletedCount = 0,
                    skippedCount = 0,
                    failedCount = targets.size,
                    reportedBytesDeleted = 0L,
                    blockedBySafetyCount = targets.size,
                )
            }

            var deletedCount = 0
            var skippedCount = 0
            var failedCount = 0
            var blockedBySafetyCount = 0
            var reportedBytesDeleted = 0L
            val confirmationUris = mutableListOf<Uri>()

            for (target in targets) {
                ensureActive()

                when (deletionSafetyGuard.evaluate(target, preloadedWhitelist = latestWhitelist)) {
                    is GuardVerdict.Missing -> {
                        skippedCount++
                        continue
                    }

                    is GuardVerdict.Blocked -> {
                        blockedBySafetyCount++
                        skippedCount++
                        continue
                    }

                    is GuardVerdict.Allowed -> Unit
                }

                when (target) {
                    is DeletionTarget.FileTarget -> {
                        val file = File(target.absolutePath)
                        if (!file.exists()) {
                            skippedCount++
                            continue
                        }
                        val actualLength = if (file.isFile) file.length() else target.expectedBytes
                        val deleted = runCatching {
                            file.delete()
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
                                    skippedCount++
                                }
                            } catch (_: SecurityException) {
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
                blockedBySafetyCount = blockedBySafetyCount,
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
        val protection = protectedPackageRegistry.evaluate(packageName)
        if (protection.isProtected) {
            return ForceStopResult(
                packageName = packageName,
                engineMode = PrivilegeMode.STANDARD,
                executedAutomatically = false,
                fallbackAppInfoIntent = null,
                blockedByProtection = true,
                blockedReason = protection.reason ?: "Paket sistem/kritis dilindungi dari Force Stop.",
            )
        }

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
