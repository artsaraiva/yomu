package com.yomu.pipeline.bubble

import android.graphics.Bitmap
import android.graphics.RectF
import com.yomu.pipeline.CropBoundsCalculator

/** How a region's bubbles were found: by the detector's look at the box, or by reading the box itself as one bubble. */
enum class RegionFound { DETECTED, FALLBACK }

/** A region's bubbles in frame coordinates, and how they were [found]. */
data class RegionBubbles(val bubbles: List<Bubble>, val found: RegionFound)

/**
 * The bubbles of [region], a box in frame pixels, from [detectedInCrop], the detector's bubbles in the frame cropped to that
 * box. Each text and balloon box moves into frame coordinates, and a bubble centred in one of [ignored] is dropped. With
 * none left, the region is read as one bubble whose glyph box is the region: it has no balloon box, since a balloon box
 * with no interior found is drawn as the ellipse inside it, while a glyph box alone fills the white around it or itself.
 * Ids count from [firstId] as the detector's count from 1, so a region joining a page numbers on after its bubbles (#579).
 */
fun regionBubbles(region: RectF, detectedInCrop: List<Bubble>, ignored: List<RectF>, firstId: Int = 1): RegionBubbles {
    val inFrame = detectedInCrop.map { bubble ->
        bubble.copy(
            id = bubble.id + firstId - 1,
            boundingBox = bubble.boundingBox.offsetBy(region),
            textRegion = bubble.textRegion?.offsetBy(region),
            balloonBox = bubble.balloonBox?.offsetBy(region)
        )
    }.centeredOutside(ignored)
    if (inFrame.isNotEmpty()) return RegionBubbles(inFrame, RegionFound.DETECTED)
    // The reader drew this box around text, so it is as sure a find as any.
    return RegionBubbles(listOf(Bubble(id = firstId, boundingBox = RectF(region), confidence = 1f, textRegion = RectF(region))), RegionFound.FALLBACK)
}

/** [page] cropped to [region], taken in whole pixels inside it, with the box in [page] the crop covers. */
internal fun cropToRegion(page: Bitmap, region: RectF): Pair<Bitmap, RectF> {
    val crop = CropBoundsCalculator.clamp(page.width, page.height, region.left.toInt(), region.top.toInt(), region.width().toInt(), region.height().toInt())
    val box = RectF(crop.x.toFloat(), crop.y.toFloat(), (crop.x + crop.width).toFloat(), (crop.y + crop.height).toFloat())
    return Bitmap.createBitmap(page, crop.x, crop.y, crop.width, crop.height) to box
}

private fun RectF.offsetBy(region: RectF): RectF = RectF(this).apply { offset(region.left, region.top) }
