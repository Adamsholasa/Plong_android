package com.plong.core.common.safety

/**
 * Pure, dependency-free hardcoded protection policy for critical Android packages.
 * Shared across app process ([ProtectedPackageRegistry]) and isolated Shizuku UserService
 * (`PlongShizukuUserService`) so critical apps can NEVER be force-stopped even if dynamic
 * context queries are unavailable.
 */
object ProtectedPackagePolicy {

    private val VALID_PACKAGE_REGEX =
        Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"

    private val PLONG_PACKAGES = setOf(
        "com.plong.app",
        "com.plong.app.debug",
    )

    private val EXACT_PROTECTED_PACKAGES = setOf(
        // Plong & Shizuku
        "com.plong.app",
        "com.plong.app.debug",
        SHIZUKU_PACKAGE,
        // Core Android framework & UI
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.shell",
        "com.android.keychain",
        "com.android.bluetooth",
        "com.android.nfc",
        "com.android.se",
        "com.android.webview",
        "com.google.android.webview",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.documentsui",
        "com.google.android.documentsui",
        "com.android.externalstorage",
        "com.android.inputdevices",
        "com.android.location.fused",
        // Google core & Play Store
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        // Phone, telecom, emergency, messaging-system & alarm/clock
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.incallui",
        "com.android.cellbroadcastreceiver",
        "com.google.android.cellbroadcastreceiver",
        "com.android.emergency",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.miui.clock",
        "com.coloros.alarmclock",
        "com.oneplus.deskclock",
        "com.sec.android.app.clockpackage",
        "com.transsion.deskclock",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        // Common keyboards / IMEs
        "com.google.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.touchtype.swiftkey",
        "com.sohu.inputmethod.sogou.xiaomi",
        "com.baidu.input_mi",
        "com.emoji.keyboard.touchpal",
        // Common stock launchers & OEM security managers
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.miui.home",
        "com.mi.android.globallauncher",
        "com.oppo.launcher",
        "com.sec.android.app.launcher",
        "com.transsion.xoslauncher",
        "com.transsion.hilauncher",
        "com.miui.securitycenter",
        "com.coloros.safecenter",
        "com.oplus.safecenter",
        "com.transsion.phonemaster",
    )

    private val PROTECTED_PREFIXES = setOf(
        "com.android.providers.",
        "com.android.networkstack",
        "com.google.android.networkstack",
        "com.android.internal.",
        "com.qualcomm.",
        "com.mediatek.",
        "com.samsung.android.providers.",
        "com.miui.system",
    )

    fun isValidPackageSyntax(packageName: String?): Boolean =
        !packageName.isNullOrBlank() && VALID_PACKAGE_REGEX.matches(packageName.trim())

    /**
     * Returns true if [packageName] is syntactically invalid, empty, or belongs to a
     * hardcoded protected system/critical/Plong/Shizuku package.
     */
    fun isHardcodedProtected(
        packageName: String?,
        ownPackageName: String? = null,
    ): Boolean {
        val normalized = packageName?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty()) return true
        if (!isValidPackageSyntax(normalized)) return true

        val ownNormalized = ownPackageName?.trim()?.lowercase()
        if (!ownNormalized.isNullOrEmpty() && normalized == ownNormalized) return true
        if (normalized in PLONG_PACKAGES) return true
        if (normalized in EXACT_PROTECTED_PACKAGES) return true
        if (PROTECTED_PREFIXES.any { prefix -> normalized.startsWith(prefix) }) return true

        // Protect any clock/alarm/launcher/systemui/telecom/ime-named core package defensively
        if (
            normalized.contains(".systemui") ||
            normalized.contains(".telecom") ||
            normalized.contains(".inputmethod") ||
            normalized.endsWith(".launcher") ||
            normalized.endsWith(".launcher3")
        ) {
            return true
        }

        return false
    }

    /**
     * Extracts package name from a flattened ComponentName string such as
     * `com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME`.
     */
    fun extractPackageFromComponentString(componentString: String?): String? {
        val raw = componentString?.trim().orEmpty()
        if (raw.isEmpty()) return null
        val slash = raw.indexOf('/')
        val candidate = if (slash > 0) raw.substring(0, slash) else raw
        return candidate.takeIf { isValidPackageSyntax(it) }
    }
}
