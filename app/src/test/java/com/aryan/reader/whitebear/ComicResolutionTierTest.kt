package com.aryan.reader.whitebear

import org.junit.Assert.assertEquals
import org.junit.Test

class ComicResolutionTierTest {
    @Test
    fun classifiesByLongSide() {
        assertEquals(ComicResolutionTier.SD, ComicResolutionTier.of(800, 1100))
        assertEquals(ComicResolutionTier.HD, ComicResolutionTier.of(1000, 1400))
        assertEquals(ComicResolutionTier.FHD, ComicResolutionTier.of(1400, 1920))
        assertEquals(ComicResolutionTier.QHD, ComicResolutionTier.of(1988, 3056))
        assertEquals(ComicResolutionTier.UHD, ComicResolutionTier.of(2800, 3900))
    }

    @Test
    fun toleratesSlightlySmallerScans() {
        assertEquals(ComicResolutionTier.FHD, ComicResolutionTier.of(1300, 1850))
        assertEquals(ComicResolutionTier.UHD, ComicResolutionTier.of(2600, 3700))
    }

    @Test
    fun landscapeAlbumsUseTheirWidth() {
        assertEquals(ComicResolutionTier.QHD, ComicResolutionTier.of(3000, 2100))
    }
}
