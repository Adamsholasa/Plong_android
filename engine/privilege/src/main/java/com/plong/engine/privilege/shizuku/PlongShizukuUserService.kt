package com.plong.engine.privilege.shizuku

import androidx.annotation.Keep
import kotlin.system.exitProcess

/**
 * Isolated Shizuku UserService running inside Shizuku's privileged shell process.
 * Strictly validates arguments before executing `pm trim-caches` or `am force-stop`.
 */
@Keep
class PlongShizukuUserService : IPlongShizukuService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun trimCaches(targetBytes: Long): Int {
        val safeBytes = targetBytes.coerceIn(1L, MAX_TRIM_BYTES)
        return runCommand(arrayOf("pm", "trim-caches", safeBytes.toString()))
    }

    override fun forceStop(packageName: String): Int {
        if (!ShizukuCommandValidator.isValidPackageName(packageName)) {
            return -1
        }
        return runCommand(arrayOf("am", "force-stop", packageName))
    }

    private fun runCommand(command: Array<String>): Int {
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

    private companion object {
        const val MAX_TRIM_BYTES = 999_999_999_999L
    }
}

object ShizukuCommandValidator {
    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackageName(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && PACKAGE_REGEX.matches(packageName)
}
