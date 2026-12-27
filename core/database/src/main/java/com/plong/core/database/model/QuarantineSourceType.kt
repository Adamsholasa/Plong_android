package com.plong.core.database.model

/**
 * Origin storage mechanism of a quarantined item stored in `filesDir/plong_quarantine/`.
 * Kept un-obfuscated under R8 full mode via `:core:database/consumer-rules.pro`.
 */
enum class QuarantineSourceType {
    LOCAL_FILE,
    SAF_DOCUMENT,
}
