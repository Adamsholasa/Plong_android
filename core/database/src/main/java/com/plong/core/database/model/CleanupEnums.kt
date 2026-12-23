package com.plong.core.database.model

enum class CleanupCategory {
    QUICK_CLEAN,
    DEEP_CLEAN,
    WHATSAPP,
    TELEGRAM,
    THERMAL_STOP,
}

enum class EngineType {
    STANDARD,
    SHIZUKU,
}

enum class CleanupStatus {
    SUCCESS,
    PARTIAL,
    CANCELLED,
    FAILED,
}
