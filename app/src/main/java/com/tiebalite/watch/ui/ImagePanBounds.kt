package com.tiebalite.watch.ui

data class ImagePanBounds(val x: Float, val y: Float)

fun imagePanBounds(
    viewportWidth: Float,
    viewportHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    scale: Float
): ImagePanBounds {
    if (
        viewportWidth <= 0f || viewportHeight <= 0f ||
        imageWidth <= 0 || imageHeight <= 0 ||
        scale <= 0f || !scale.isFinite()
    ) {
        return ImagePanBounds(0f, 0f)
    }

    val fitScale = minOf(viewportWidth / imageWidth, viewportHeight / imageHeight)
    val fittedWidth = imageWidth * fitScale
    val fittedHeight = imageHeight * fitScale
    return ImagePanBounds(
        ((fittedWidth * scale - viewportWidth) / 2f).coerceAtLeast(0f),
        ((fittedHeight * scale - viewportHeight) / 2f).coerceAtLeast(0f)
    )
}
