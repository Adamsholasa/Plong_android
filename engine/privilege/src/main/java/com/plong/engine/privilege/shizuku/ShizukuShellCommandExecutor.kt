package com.plong.engine.privilege.shizuku

import android.content.Context
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.ResultReceiver
import android.provider.Settings
import android.util.Log
import com.plong.core.common.safety.ProtectedPackagePolicy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.io.File
import java.io.FileInputStream
import kotlin.concurrent.thread

/**
 * Fallback privileged command executor using official `ShizukuBinderWrapper` + AOSP
 * `SHELL_COMMAND_TRANSACTION` (`0x5f434d44`).
 *
 * Bypasses `ShizukuServiceStarter` / `LoadedApk.makeApplicationInner`, which crashes with NPE on
 * Android 16 (SDK 36) / Infinix XOS when binding a `UserService`, while keeping every
 * [ProtectedPackagePolicy] and [ShizukuCommandValidator] check strictly fail-closed.
 */
object ShizukuShellCommandExecutor {

    private const val TAG = "PlongShizuku"
    private const val SHELL_COMMAND_TRANSACTION =
        ('_'.code shl 24) or ('C'.code shl 16) or ('M'.code shl 8) or 'D'.code
    private const val MAX_TRIM_BYTES = 999_999_999_999L
    private const val COMMAND_TIMEOUT_MS = 10_000L
    const val EXIT_CODE_BLOCKED_PROTECTED = -10
    const val EXIT_CODE_UNVERIFIABLE = -11

    data class ShellResult(
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
    )

    suspend fun trimCaches(targetBytes: Long): ShellResult {
        val safeBytes = targetBytes.coerceIn(1L, MAX_TRIM_BYTES)
        val result = executeSystemServiceShell(
            serviceName = "package",
            args = arrayOf("trim-caches", safeBytes.toString()),
        )
        if (result.exitCode == 0) {
            Log.i(TAG, "BinderWrapper trim-caches OK (exit=0, out='${result.stdout.take(240)}')")
        } else {
            Log.w(
                TAG,
                "BinderWrapper trim-caches FAILED (exit=${result.exitCode}, out='${result.stdout.take(300)}', err='${result.stderr.take(300)}')",
            )
        }
        return result
    }

    suspend fun forceStopFailClosed(
        context: Context,
        packageName: String,
    ): ShellResult {
        val normalized = packageName.trim()
        if (!ShizukuCommandValidator.isSafeToForceStop(normalized)) {
            return ShellResult(EXIT_CODE_BLOCKED_PROTECTED, "", "Protected by hardcoded policy.")
        }

        // 1. Verify package exists via `package path <pkg>` (fail-closed).
        val pathResult = executeSystemServiceShell(
            serviceName = "package",
            args = arrayOf("path", normalized),
        )
        if (pathResult.exitCode != 0 || !pathResult.stdout.contains("package:")) {
            Log.w(
                TAG,
                "BinderWrapper forceStop blocked (unverifiable pkg=$normalized, exit=${pathResult.exitCode})",
            )
            return ShellResult(EXIT_CODE_UNVERIFIABLE, pathResult.stdout, pathResult.stderr)
        }

        // 2. Verify not active default IME (fail-closed).
        val activeImeRaw = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD,
            )
        }.getOrNull()
        val activeImePkg = ProtectedPackagePolicy.extractPackageFromComponentString(activeImeRaw)
        if (activeImePkg != null && activeImePkg.equals(normalized, ignoreCase = true)) {
            return ShellResult(EXIT_CODE_BLOCKED_PROTECTED, "", "Active IME is protected.")
        }

        // 3. Verify not active Home launcher via `package resolve-activity` (fail-closed).
        val homeResult = executeSystemServiceShell(
            serviceName = "package",
            args = arrayOf(
                "resolve-activity",
                "--brief",
                "-c",
                "android.intent.category.HOME",
                "-a",
                "android.intent.action.MAIN",
            ),
        )
        if (homeResult.exitCode == 0 && containsPackageInBriefOutput(homeResult.stdout, normalized)) {
            return ShellResult(EXIT_CODE_BLOCKED_PROTECTED, "", "Active Home launcher is protected.")
        }

        val stopResult = executeSystemServiceShell(
            serviceName = "activity",
            args = arrayOf("force-stop", normalized),
        )
        if (stopResult.exitCode == 0) {
            Log.i(TAG, "BinderWrapper force-stop OK: pkg=$normalized")
        } else {
            Log.w(
                TAG,
                "BinderWrapper force-stop FAILED: pkg=$normalized exit=${stopResult.exitCode} err='${stopResult.stderr.take(300)}'",
            )
        }
        return stopResult
    }

    internal fun containsPackageInBriefOutput(output: String, packageName: String): Boolean {
        return output.lineSequence().any { line ->
            val extracted = ProtectedPackagePolicy.extractPackageFromComponentString(line.trim())
            extracted != null && extracted.equals(packageName, ignoreCase = true)
        }
    }

    private suspend fun executeSystemServiceShell(
        serviceName: String,
        args: Array<String>,
    ): ShellResult {
        val rawBinder = SystemServiceHelper.getSystemService(serviceName)
        if (rawBinder == null) {
            Log.e(TAG, "SystemServiceHelper.getSystemService('$serviceName') returned null")
            return ShellResult(-1, "", "System service '$serviceName' unavailable")
        }

        val wrappedBinder = ShizukuBinderWrapper(rawBinder)
        val inFd = try {
            ParcelFileDescriptor.open(File("/dev/null"), ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (t: Throwable) {
            return ShellResult(-1, "", "Failed to open /dev/null: ${t.message}")
        }

        val outPipe = try {
            ParcelFileDescriptor.createPipe()
        } catch (t: Throwable) {
            runCatching { inFd.close() }
            return ShellResult(-1, "", "Failed to create stdout pipe: ${t.message}")
        }

        val errPipe = try {
            ParcelFileDescriptor.createPipe()
        } catch (t: Throwable) {
            runCatching { inFd.close() }
            runCatching { outPipe[0].close() }
            runCatching { outPipe[1].close() }
            return ShellResult(-1, "", "Failed to create stderr pipe: ${t.message}")
        }

        val stdoutBuilder = StringBuilder()
        val stderrBuilder = StringBuilder()

        val stdoutReader = thread(start = true, isDaemon = true, name = "plong-shz-out") {
            runCatching {
                FileInputStream(outPipe[0].fileDescriptor).bufferedReader().use {
                    stdoutBuilder.append(it.readText())
                }
            }
        }
        val stderrReader = thread(start = true, isDaemon = true, name = "plong-shz-err") {
            runCatching {
                FileInputStream(errPipe[0].fileDescriptor).bufferedReader().use {
                    stderrBuilder.append(it.readText())
                }
            }
        }

        val resultDeferred = CompletableDeferred<Int>()
        val receiver = object : ResultReceiver(null) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                if (!resultDeferred.isCompleted) {
                    resultDeferred.complete(resultCode)
                }
            }
        }

        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeFileDescriptor(inFd.fileDescriptor)
            data.writeFileDescriptor(outPipe[1].fileDescriptor)
            data.writeFileDescriptor(errPipe[1].fileDescriptor)
            data.writeStringArray(args)
            // Null ShellCallback binder
            data.writeStrongBinder(null)
            // ResultReceiver receives exact shell command exit code
            receiver.writeToParcel(data, 0)

            val transacted = wrappedBinder.transact(SHELL_COMMAND_TRANSACTION, data, reply, 0)
            reply.readException()

            // Close write ends in our process so pipe readers reach EOF cleanly once remote finishes.
            runCatching { outPipe[1].close() }
            runCatching { errPipe[1].close() }

            if (!transacted) {
                Log.w(TAG, "BinderWrapper transact($serviceName ${args.joinToString(" ")}) returned false")
                return ShellResult(-1, "", "Shell command transaction rejected")
            }

            val exitCode = withTimeoutOrNull(COMMAND_TIMEOUT_MS) {
                resultDeferred.await()
            } ?: -2

            runCatching { stdoutReader.join(1_500L) }
            runCatching { stderrReader.join(1_500L) }

            return ShellResult(
                exitCode = exitCode,
                stdout = stdoutBuilder.toString().trim(),
                stderr = stderrBuilder.toString().trim(),
            )
        } catch (t: Throwable) {
            Log.e(
                TAG,
                "BinderWrapper transact exception ($serviceName ${args.joinToString(" ")}): ${t.javaClass.simpleName}: ${t.message}",
                t,
            )
            return ShellResult(-1, stdoutBuilder.toString().trim(), "${t.javaClass.simpleName}: ${t.message}")
        } finally {
            data.recycle()
            reply.recycle()
            runCatching { inFd.close() }
            runCatching { outPipe[0].close() }
            runCatching { outPipe[1].close() }
            runCatching { errPipe[0].close() }
            runCatching { errPipe[1].close() }
        }
    }
}
