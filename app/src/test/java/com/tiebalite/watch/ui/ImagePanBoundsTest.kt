package com.tiebalite.watch.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ImagePanBoundsTest {
    @Test
    fun fitImageBoundsRespectSourceAspectRatio() {
        assertEquals(
            ImagePanBounds(233f, 0f),
            imagePanBounds(466f, 466f, 932, 466, 2f)
        )
        assertEquals(
            ImagePanBounds(0f, 233f),
            imagePanBounds(466f, 466f, 466, 932, 2f)
        )
        assertEquals(
            ImagePanBounds(233f, 233f),
            imagePanBounds(466f, 466f, 466, 466, 2f)
        )
    }

    @Test
    fun oneToOneScaleHasNoPanRangeAndSmallerScaleNarrowsIt() {
        assertEquals(
            ImagePanBounds(0f, 0f),
            imagePanBounds(466f, 466f, 932, 466, 1f)
        )

        val atTwoX = imagePanBounds(466f, 466f, 466, 466, 2f)
        val atOneAndHalfX = imagePanBounds(466f, 466f, 466, 466, 1.5f)

        assertEquals(233f, atTwoX.x, 0f)
        assertEquals(116.5f, atOneAndHalfX.x, 0f)
        assertEquals(116.5f, atOneAndHalfX.y, 0f)
    }

    @Test
    fun unknownOrInvalidDimensionsAndViewportHaveZeroPanRange() {
        assertEquals(
            ImagePanBounds(0f, 0f),
            imagePanBounds(466f, 466f, 0, 300, 3f)
        )
        assertEquals(
            ImagePanBounds(0f, 0f),
            imagePanBounds(466f, -1f, 300, 300, 3f)
        )
        assertEquals(
            ImagePanBounds(0f, 0f),
            imagePanBounds(466f, 466f, 300, 300, Float.NaN)
        )
        assertEquals(
            ImagePanBounds(0f, 0f),
            imagePanBounds(466f, 466f, 300, 300, Float.POSITIVE_INFINITY)
        )
    }
}
