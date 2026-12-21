package com.example.locatorexplorer.ui

import com.example.locatorexplorer.model.Bounds
import com.example.locatorexplorer.parse.HierarchyMetrics
import org.junit.Assert.assertEquals
import org.junit.Test

class HierarchyToImageMapperTest {

    @Test
    fun mapsHierarchyBoundsToImageHalfScale() {
        val mapper = HierarchyToImageMapper(HierarchyMetrics(1080, 2400), 540.0, 1200.0)
        val mapped = mapper.boundsToImage(Bounds(100, 200, 300, 400))
        assertEquals(50, mapped.left)
        assertEquals(100, mapped.top)
        assertEquals(150, mapped.right)
        assertEquals(200, mapped.bottom)
    }

    @Test
    fun mapsClickBackToHierarchy() {
        val mapper = HierarchyToImageMapper(HierarchyMetrics(1080, 2400), 540.0, 1200.0)
        val (hx, hy) = mapper.imagePointToHierarchy(108.0, 240.0)
        assertEquals(216, hx)
        assertEquals(480, hy)
    }
}
