package com.plong.core.common.oem

import org.junit.Assert.assertEquals
import org.junit.Test

class OemDetectorTest {

    @Test
    fun detect_identifiesSupportedIndonesianOems() {
        assertEquals(OemType.XIAOMI, OemDetector.detect("Xiaomi", "Redmi"))
        assertEquals(OemType.XIAOMI, OemDetector.detect("Xiaomi", "POCO"))
        assertEquals(OemType.INFINIX_TRANSSION, OemDetector.detect("INFINIX MOBILITY LIMITED", "Infinix"))
        assertEquals(OemType.INFINIX_TRANSSION, OemDetector.detect("TECNO MOBILE LIMITED", "TECNO"))
        assertEquals(OemType.OPPO_COLOROS, OemDetector.detect("OPPO", "OPPO"))
        assertEquals(OemType.OPPO_COLOROS, OemDetector.detect("realme", "realme"))
        assertEquals(OemType.OTHER, OemDetector.detect("Google", "google"))
        assertEquals(OemType.OTHER, OemDetector.detect(null, null))
    }
}
