package com.plong.engine.privilege.shizuku

import androidx.annotation.Keep
import com.plong.core.common.safety.ProtectedPackagePolicy
import kotlin.system.exitProcess

/**
 * Isolated Shizuku UserService running inside Shizuku's privileged shell process.
 * Strictly re-validates every package against [ProtectedPackagePolicy], active IME,
 * active Home launcher, and installed package verification (fail-closed) right before
 * executing `am force-stop`.
 */
@Keep
class PlongShizukuUserService : IPlongShizukuService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun trimCaches(targetBytes: Long): Int {
        val safeBytes = targetBytes.coerceIn(1L, MAX_TRIM_BYTES)
        return runCommandExitCode(arrayOf("pm", "trim-caches", safeBytes.toString()))
    }

    override fun forceStop(packageName: String): Int {
        val normalized = packageName.trim()
        if (!ShizukuCommandValidator.isSafeToForceStop(normalized)) {
            return EXIT_CODE_BLOCKED_PROTECTED
        }

        // Fail-closed: verify package is genuinely installed and not active IME or active Home launcher.
        val pmPathOutput = runCommandOutput(arrayOf("pm", "path", normalized))
        if (pmPathOutput.isNullOrBlank() || !pmPathOutput.contains("package:")) {
            return EXIT_CODE_UNVERIFIABLE
        }

        val activeImePkg = ProtectedPackagePolicy.extractPackageFromComponentString(
            runCommandOutput(arrayOf("settings", "get", "secure", "default_input_method")),
        )
        if (activeImePkg != null && activeImePkg.equals(normalized, ignoreCase = true)) {
            return EXIT_CODE_BLOCKED_PROTECTED
        }

        val homeResolveOutput = runCommandOutput(
            arrayOf(
                "cmd",
                "package",
                "resolve-activity",
                "--brief",
                "-c",
                "android.intent.category.HOME",
                "-a",
                "android.intent.action.MAIN",
            ),
        )
        if (homeResolveOutput != null && containsPackageInBriefOutput(homeResolveOutput, normalized)) {
            return EXIT_CODE_BLOCKED_PROTECTED
        }

        return runCommandExitCode(arrayOf("am", "force-stop", normalized))
    }

    private fun containsPackageInBriefOutput(output: String, packageName: String): Boolean {
        return output.lineSequence().any { line ->
            val extracted = ProtectedPackagePolicy.extractPackageFromComponentString(line.trim())
            extracted != null && extracted.equals(packageName, ignoreCase = true)
        }
    }

    private fun runCommandExitCode(command: Array<String>): Int {
        return try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            process.inputStream.bufferedReader().use { it.readText() }
            process.waitFor()
        } catch (_: Throwable) {
            -1
        }
    }

    private fun runCommandOutput(command: Array<String>): String? {
        return try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .start()
            val text = process.inputStream.bufferedReader().use { it.readText() }
            val code = process.waitFor()
            if (code == 0) text.trim() else null
        } catch (_: Throwable) {
            null
        }
    }

    private companion object {
        const val MAX_TRIM_BYTES = 999_999_999_999L
        const val EXIT_CODE_BLOCKED_PROTECTED = -10
        const val EXIT_CODE_UNVERIFIABLE = -11
    }
}

object ShizukuCommandValidator {

    fun isValidPackageName(packageName: String?): Boolean =
        ProtectedPackagePolicy.isValidPackageSyntax(packageName)

    /**
     * Returns true ONLY if [packageName] has valid package syntax AND is NOT protected by
     * [ProtectedPackagePolicy].
     */
    fun isSafeToForceStop(packageName: String?): Boolean =
        isValidPackageName(packageName) && !ProtectedPackagePolicy.isHardcodedProtected(packageName)
}
