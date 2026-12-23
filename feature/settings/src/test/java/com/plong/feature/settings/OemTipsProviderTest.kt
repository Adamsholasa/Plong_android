package com.plong.feature.settings

import com.plong.core.common.oem.OemType
import org.junit.Assert.assertEquals
import org.junit.Test

class OemTipsProviderTest {

    @Test
    fun buildOrderedGuides_placesDetectedOemFirst() {
        assertEquals(OemType.XIAOMI, OemTipsProvider.buildOrderedGuides(OemType.XIAOMI).first().oemType)
        assertEquals(
            OemType.INFINIX_TRANSSION,
            OemTipsProvider.buildOrderedGuides(OemType.INFINIX_TRANSSION).first().oemType,
        )
        assertEquals(
            OemType.OPPO_COLOROS,
            OemTipsProvider.buildOrderedGuides(OemType.OPPO_COLOROS).first().oemType,
        )
    }
}
