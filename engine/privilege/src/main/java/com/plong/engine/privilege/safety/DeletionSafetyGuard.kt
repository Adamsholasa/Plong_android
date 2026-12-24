package com.plong.engine.privilege.safety

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.plong.core.common.safety.ChatDatabaseSafetyPolicy
import com.plong.core.common.safety.ProtectedPackageRegistry
import com.plong.core.common.safety.WhitelistMatcher
import com.plong.core.datastore.PlongPreferencesDataSource
import com.plong.engine.privilege.DeletionTarget
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import javax.inject.Inject
import javax.inject.Singleton

enum class GuardBlockReason {
    PROTECTED_DATABASE_OR_BACKUP,
    PROTECTED_MESSAGING_OR_ACTIVE_APP,
    WHITELISTED,
    SYMLINK_OR_PATH_TRAVERSAL,
    OUT_OF_ALLOWED_SCOPE,
    PARENT_CHANGED,
    IDENTITY_CHANGED,
    PERMISSION_REVOKED_OR_DENIED,
    AMBIGUOUS_OR_UNVERIFIABLE,
}

sealed interface GuardVerdict {
    data object Allowed : GuardVerdict
    data object Missing : GuardVerdict
    data class Blocked(
        val reason: GuardBlockReason,
        val detail: String,
    ) : GuardVerdict
}

/**
 * Pure JVM-testable validator for [DeletionTarget.FileTarget] enforcing fail-closed checks:
 * symlink detection, canonical path scope boundary, parent directory stability, identity
 * stability (name/size/lastModified), chat database/backup protection, active app protection,
 * and latest whitelist matching.
 */
object FileTargetSafetyValidator {

    private const val MAX_PROTECTED_INSPECT_DEPTH = 4

    fun validateFileTarget(
        target: DeletionTarget.FileTarget,
        allowedRoots: List<File>,
        latestWhitelist: Set<String>,
        isAppPackageProtectedOrActive: (String) -> Boolean = { true },
    ): GuardVerdict {
        val rawPath = target.absolutePath.trim()
        if (rawPath.isEmpty()) {
            return GuardVerdict.Blocked(GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE, "Path kosong")
        }

        // Reject raw path traversal segments
        val normalizedSlashes = rawPath.replace('\\', '/')
        if (normalizedSlashes.split('/').any { it == ".." }) {
            return GuardVerdict.Blocked(
                GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
                "Path traversal ('..') terdeteksi",
            )
        }

        val file = File(rawPath)

        // Check chat database / backup / messaging app root before touching filesystem
        if (
            ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(rawPath, target.expectedName ?: file.name) ||
            ChatDatabaseSafetyPolicy.isProtectedMessagingAppRoot(rawPath, target.expectedName ?: file.name)
        ) {
            return GuardVerdict.Blocked(
                GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
                "Database/backup atau direktori chat dilindungi",
            )
        }

        if (WhitelistMatcher.isWhitelisted(rawPath, latestWhitelist, target.displayPath)) {
            return GuardVerdict.Blocked(GuardBlockReason.WHITELISTED, "Target masuk dalam Whitelist")
        }

        return try {
            val nioPath: Path = file.toPath()
            if (!Files.exists(nioPath, LinkOption.NOFOLLOW_LINKS)) {
                return GuardVerdict.Missing
            }

            // Symlink check on target itself (NOFOLLOW_LINKS)
            if (Files.isSymbolicLink(nioPath)) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
                    "Target adalah symbolic link",
                )
            }

            val canonicalFile = file.canonicalFile
            val canonicalPath = canonicalFile.path

            // Verify canonical path lies inside allowed roots (segment boundary)
            val effectiveRoots = buildList {
                target.allowedRootPath?.takeIf { it.isNotBlank() }?.let { add(File(it)) }
                if (isEmpty()) addAll(allowedRoots)
            }.mapNotNull { root -> runCatching { root.canonicalFile }.getOrNull() }

            if (effectiveRoots.isEmpty()) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.OUT_OF_ALLOWED_SCOPE,
                    "Tidak ada root cakupan aman yang dapat diverifikasi",
                )
            }

            val matchingRoot = effectiveRoots.firstOrNull { root ->
                isWithinRootBoundary(canonicalPath, root.path)
            } ?: return GuardVerdict.Blocked(
                GuardBlockReason.OUT_OF_ALLOWED_SCOPE,
                "Canonical path berada di luar cakupan direktori yang diizinkan",
            )

            // Reject if any parent component between target and matchingRoot is a symlink
            if (hasSymlinkAncestorWithinRoot(nioPath, matchingRoot.toPath())) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.SYMLINK_OR_PATH_TRAVERSAL,
                    "Direktori induk mengandung symbolic link",
                )
            }

            // Re-check chat DB, messaging root, and whitelist against resolved canonical path
            if (
                ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(canonicalPath, canonicalFile.name) ||
                ChatDatabaseSafetyPolicy.isProtectedMessagingAppRoot(canonicalPath, canonicalFile.name)
            ) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
                    "Canonical path mengarah ke database/backup atau folder chat terlindungi",
                )
            }

            if (WhitelistMatcher.isWhitelisted(canonicalPath, latestWhitelist, target.displayPath)) {
                return GuardVerdict.Blocked(GuardBlockReason.WHITELISTED, "Canonical path masuk Whitelist")
            }

            // Verify parent directory has not unexpectedly changed since scan
            if (!target.expectedParentPath.isNullOrBlank()) {
                val expectedParentCanonical = File(target.expectedParentPath).canonicalPath
                val actualParentCanonical = file.parentFile?.canonicalPath
                if (actualParentCanonical == null || actualParentCanonical != expectedParentCanonical) {
                    return GuardVerdict.Blocked(
                        GuardBlockReason.PARENT_CHANGED,
                        "Direktori induk berubah sejak pemindaian",
                    )
                }
            }

            // Protect active app directories inside Android/media/<pkg> or Android/data/<pkg>
            val appDirPackage = extractAndroidAppDirectoryPackage(canonicalPath)
            if (appDirPackage != null) {
                if (
                    ChatDatabaseSafetyPolicy.isProtectedMessagingPackage(appDirPackage) ||
                    isAppPackageProtectedOrActive(appDirPackage)
                ) {
                    return GuardVerdict.Blocked(
                        GuardBlockReason.PROTECTED_MESSAGING_OR_ACTIVE_APP,
                        "Direktori aplikasi aktif atau dilindungi ($appDirPackage)",
                    )
                }
            }

            // Identity checks: name, size, lastModified
            if (!target.expectedName.isNullOrBlank() && file.name != target.expectedName) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.IDENTITY_CHANGED,
                    "Nama file berubah sejak pemindaian",
                )
            }

            if (Files.isRegularFile(nioPath, LinkOption.NOFOLLOW_LINKS)) {
                if (target.expectedBytes > 0L && file.length() != target.expectedBytes) {
                    return GuardVerdict.Blocked(
                        GuardBlockReason.IDENTITY_CHANGED,
                        "Ukuran file berubah sejak pemindaian",
                    )
                }
                if (
                    target.expectedLastModifiedMs != null &&
                    target.expectedLastModifiedMs > 0L &&
                    file.lastModified() != target.expectedLastModifiedMs
                ) {
                    return GuardVerdict.Blocked(
                        GuardBlockReason.IDENTITY_CHANGED,
                        "Waktu modifikasi file berubah sejak pemindaian",
                    )
                }
            } else if (Files.isDirectory(nioPath, LinkOption.NOFOLLOW_LINKS)) {
                if (directoryContainsProtectedData(canonicalFile, latestWhitelist, depth = 0)) {
                    return GuardVerdict.Blocked(
                        GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
                        "Direktori berisi file/folder terlindungi atau whitelisted",
                    )
                }
            } else {
                return GuardVerdict.Blocked(
                    GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE,
                    "Tipe target file tidak dikenali",
                )
            }

            GuardVerdict.Allowed
        } catch (t: Throwable) {
            GuardVerdict.Blocked(
                GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE,
                "Gagal memverifikasi keamanan file: ${t.javaClass.simpleName}",
            )
        }
    }

    internal fun isWithinRootBoundary(canonicalTarget: String, canonicalRoot: String): Boolean {
        val normTarget = canonicalTarget.trimEnd(File.separatorChar)
        val normRoot = canonicalRoot.trimEnd(File.separatorChar)
        if (normTarget == normRoot) return false // Never allow deleting the root itself!
        return normTarget.startsWith("$normRoot${File.separatorChar}")
    }

    private fun hasSymlinkAncestorWithinRoot(targetPath: Path, rootCanonicalPath: Path): Boolean {
        var current: Path? = targetPath.parent
        var guard = 0
        while (current != null && guard < 64) {
            guard++
            if (Files.isSymbolicLink(current)) return true
            val currentCanonical = runCatching { current.toRealPath() }.getOrNull() ?: return true
            if (currentCanonical == rootCanonicalPath) return false
            if (!currentCanonical.startsWith(rootCanonicalPath)) return false
            current = current.parent
        }
        return false
    }

    internal fun extractAndroidAppDirectoryPackage(canonicalPath: String): String? {
        val normalized = canonicalPath.replace('\\', '/')
        val markers = listOf("/Android/media/", "/Android/data/")
        for (marker in markers) {
            val idx = normalized.indexOf(marker, ignoreCase = true)
            if (idx >= 0) {
                val remainder = normalized.substring(idx + marker.length)
                val pkgSegment = remainder.substringBefore('/').trim()
                if (pkgSegment.contains('.')) return pkgSegment
            }
        }
        return null
    }

    private fun directoryContainsProtectedData(
        dir: File,
        latestWhitelist: Set<String>,
        depth: Int,
    ): Boolean {
        if (depth > MAX_PROTECTED_INSPECT_DEPTH) {
            // Fail closed if directory nesting exceeds safe inspection depth
            return true
        }
        val children = dir.listFiles() ?: return true
        for (child in children) {
            val childPath = child.toPath()
            if (Files.isSymbolicLink(childPath)) return true
            if (
                ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(child.absolutePath, child.name) ||
                ChatDatabaseSafetyPolicy.isProtectedDirectoryName(child.name) ||
                WhitelistMatcher.isWhitelisted(child.absolutePath, latestWhitelist)
            ) {
                return true
            }
            if (child.isDirectory && directoryContainsProtectedData(child, latestWhitelist, depth + 1)) {
                return true
            }
        }
        return false
    }
}

/**
 * Pure JVM-testable metadata validator for [DeletionTarget.UriTarget] (SAF & MediaStore).
 * Per security design override: does NOT run symlink/canonical path checks on content URIs
 * to avoid false rejections on valid media; validates existence, access/persistence permission,
 * metadata (size/name), database/backup protection, and [WhitelistMatcher].
 */
object UriTargetSafetyValidator {

    data class LiveUriMetadata(
        val exists: Boolean,
        val hasAccessPermission: Boolean,
        val liveName: String?,
        val liveSizeBytes: Long?,
        val isDirectory: Boolean = false,
    )

    fun validateUriMetadata(
        uriString: String,
        targetDisplayPath: String?,
        expectedName: String?,
        expectedBytes: Long,
        latestWhitelist: Set<String>,
        live: LiveUriMetadata,
    ): GuardVerdict {
        val normalizedUri = uriString.trim()
        if (!normalizedUri.startsWith("content://", ignoreCase = true)) {
            return GuardVerdict.Blocked(
                GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE,
                "Skema URI bukan content://",
            )
        }

        val combinedPath = listOfNotNull(targetDisplayPath, normalizedUri).joinToString("/")
        if (
            ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(combinedPath, expectedName) ||
            ChatDatabaseSafetyPolicy.isProtectedMessagingAppRoot(combinedPath, expectedName)
        ) {
            return GuardVerdict.Blocked(
                GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
                "URI mengarah ke database/backup atau folder chat terlindungi",
            )
        }

        if (WhitelistMatcher.isWhitelisted(normalizedUri, latestWhitelist, targetDisplayPath)) {
            return GuardVerdict.Blocked(GuardBlockReason.WHITELISTED, "URI masuk dalam Whitelist")
        }

        if (!live.hasAccessPermission) {
            return GuardVerdict.Blocked(
                GuardBlockReason.PERMISSION_REVOKED_OR_DENIED,
                "Izin akses atau persistensi URI telah dicabut",
            )
        }

        if (!live.exists) {
            return GuardVerdict.Missing
        }

        // Re-verify live document/media name against chat DB protection and whitelist
        val liveName = live.liveName
        if (!liveName.isNullOrBlank()) {
            if (ChatDatabaseSafetyPolicy.isProtectedChatOrDatabase(combinedPath, liveName)) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.PROTECTED_DATABASE_OR_BACKUP,
                    "Nama file aktual termasuk database/backup terlindungi",
                )
            }
            if (!expectedName.isNullOrBlank() && liveName != expectedName) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.IDENTITY_CHANGED,
                    "Nama file pada URI berubah sejak pemindaian",
                )
            }
        }

        if (!live.isDirectory && expectedBytes > 0L && live.liveSizeBytes != null && live.liveSizeBytes > 0L) {
            if (live.liveSizeBytes != expectedBytes) {
                return GuardVerdict.Blocked(
                    GuardBlockReason.IDENTITY_CHANGED,
                    "Ukuran file pada URI berubah sejak pemindaian",
                )
            }
        }

        return GuardVerdict.Allowed
    }
}

/**
 * Centralized fail-closed deletion guard invoked right before every destructive operation.
 */
@Singleton
class DeletionSafetyGuard @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: PlongPreferencesDataSource,
    private val protectedPackageRegistry: ProtectedPackageRegistry,
) {

    suspend fun evaluate(
        target: DeletionTarget,
        preloadedWhitelist: Set<String>? = null,
    ): GuardVerdict {
        val latestWhitelist = preloadedWhitelist ?: com.plong.core.common.coroutines.runCatchingCancellable {
            preferencesDataSource.preferencesFlow.first().whitelistUris
        }.getOrElse {
            // Fail closed if whitelist cannot be read!
            return GuardVerdict.Blocked(
                GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE,
                "Gagal membaca Whitelist terbaru dari DataStore",
            )
        }

        return when (target) {
            is DeletionTarget.FileTarget -> evaluateFileTarget(target, latestWhitelist)
            is DeletionTarget.UriTarget -> evaluateUriTarget(target, latestWhitelist)
        }
    }

    fun deleteDirectorySafely(
        target: DeletionTarget.FileTarget,
        latestWhitelist: Set<String>,
    ): SafeRecursiveDirectoryDeleter.RecursiveDeleteReport {
        return SafeRecursiveDirectoryDeleter.deleteDirectorySafely(
            target = target,
            allowedRoots = buildAllowedRoots(),
            latestWhitelist = latestWhitelist,
            isAppPackageProtectedOrActive = { pkg ->
                isAppDirectoryPackageProtectedOrActive(pkg)
            },
        )
    }

    private fun buildAllowedRoots(): List<File> = buildList {
        context.cacheDir?.let(::add)
        context.externalCacheDir?.let(::add)
        runCatching { Environment.getExternalStorageDirectory() }.getOrNull()?.let(::add)
    }

    private fun evaluateFileTarget(
        target: DeletionTarget.FileTarget,
        latestWhitelist: Set<String>,
    ): GuardVerdict {
        return FileTargetSafetyValidator.validateFileTarget(
            target = target,
            allowedRoots = buildAllowedRoots(),
            latestWhitelist = latestWhitelist,
            isAppPackageProtectedOrActive = { pkg ->
                isAppDirectoryPackageProtectedOrActive(pkg)
            },
        )
    }

    private fun isAppDirectoryPackageProtectedOrActive(packageName: String): Boolean {
        if (ChatDatabaseSafetyPolicy.isProtectedMessagingPackage(packageName)) return true
        if (com.plong.core.common.safety.ProtectedPackagePolicy.isHardcodedProtected(packageName, context.packageName)) {
            return true
        }
        if (packageName.lowercase() in protectedPackageRegistry.collectDynamicProtectedPackages()) {
            return true
        }
        if (isPackageVisibleInstalled(packageName)) return true

        // On Android 11+ (API 30+), without QUERY_ALL_PACKAGES we cannot prove an arbitrary
        // package is uninstalled, so fail closed and protect its directory.
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            return true
        }

        val installedLegacy = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getInstalledPackages(0).map { it.packageName }.toSet()
        }.getOrNull() ?: return true

        return packageName in installedLegacy
    }

    private fun evaluateUriTarget(
        target: DeletionTarget.UriTarget,
        latestWhitelist: Set<String>,
    ): GuardVerdict {
        val isSaf = target.isSafDocument || DocumentsContract.isDocumentUri(context, target.uri)
        val liveMetadata = if (isSaf) {
            inspectSafUri(target.uri)
        } else {
            inspectMediaStoreUri(target.uri)
        } ?: return GuardVerdict.Blocked(
            GuardBlockReason.AMBIGUOUS_OR_UNVERIFIABLE,
            "Metadata URI tidak dapat diverifikasi",
        )

        return UriTargetSafetyValidator.validateUriMetadata(
            uriString = target.uri.toString(),
            targetDisplayPath = target.displayPath,
            expectedName = target.expectedName,
            expectedBytes = target.expectedBytes,
            latestWhitelist = latestWhitelist,
            live = liveMetadata,
        )
    }

    private fun inspectSafUri(uri: Uri): UriTargetSafetyValidator.LiveUriMetadata? {
        return try {
            val hasPersistedGrant = hasMatchingPersistedWriteGrant(uri)
            val doc = DocumentFile.fromSingleUri(context, uri)
            val exists = doc?.exists() == true
            val writable = hasPersistedGrant && (doc?.canWrite() == true)
            UriTargetSafetyValidator.LiveUriMetadata(
                exists = exists,
                hasAccessPermission = hasPersistedGrant && (!exists || writable),
                liveName = doc?.name,
                liveSizeBytes = doc?.length(),
                isDirectory = doc?.isDirectory == true,
            )
        } catch (_: SecurityException) {
            UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = false,
                liveName = null,
                liveSizeBytes = null,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun hasMatchingPersistedWriteGrant(documentUri: Uri): Boolean {
        val targetStr = documentUri.toString()
        val targetTreeId = runCatching { DocumentsContract.getTreeDocumentId(documentUri) }.getOrNull()
        val persisted = runCatching { context.contentResolver.persistedUriPermissions }.getOrDefault(emptyList())
        return persisted.any { perm ->
            if (!perm.isReadPermission || !perm.isWritePermission) return@any false
            val permUri = perm.uri
            if (permUri == documentUri || targetStr.startsWith(permUri.toString())) return@any true
            if (targetTreeId != null) {
                val grantTreeId = runCatching { DocumentsContract.getTreeDocumentId(permUri) }.getOrNull()
                grantTreeId != null && grantTreeId == targetTreeId
            } else {
                false
            }
        }
    }

    private fun inspectMediaStoreUri(uri: Uri): UriTargetSafetyValidator.LiveUriMetadata? {
        return try {
            val projection = arrayOf(
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
            )
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) {
                    return UriTargetSafetyValidator.LiveUriMetadata(
                        exists = false,
                        hasAccessPermission = true,
                        liveName = null,
                        liveSizeBytes = null,
                    )
                }
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                UriTargetSafetyValidator.LiveUriMetadata(
                    exists = true,
                    hasAccessPermission = true,
                    liveName = if (nameCol >= 0) cursor.getString(nameCol) else null,
                    liveSizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol) else null,
                )
            } ?: UriTargetSafetyValidator.LiveUriMetadata(
                exists = false,
                hasAccessPermission = true,
                liveName = null,
                liveSizeBytes = null,
            )
        } catch (_: SecurityException) {
            UriTargetSafetyValidator.LiveUriMetadata(
                exists = true,
                hasAccessPermission = false,
                liveName = null,
                liveSizeBytes = null,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPackageVisibleInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)
    }
}
