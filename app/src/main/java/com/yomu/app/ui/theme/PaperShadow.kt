package com.yomu.app.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * How high a sheet of paper sits (`docs/design/paper-mache-visual-system.md`). Every level but [Page] casts one hard
 * shadow: the surface's own shape in [YomuColors.shadow], moved right by [shadowX] and down by [shadowY], with no blur.
 * A pressed or disabled surface drops to [Page] and lies flat.
 */
enum class PaperElevation(val offset: Int) {
    Page(0), Card(3), Popup(5), OverlayControl(1);

    /** How far right the shadow lies, in dp: half the offset, as if lit from the top left. */
    val shadowX: Float get() = offset / 2f

    /** How far down the shadow lies, in dp. */
    val shadowY: Float get() = offset.toFloat()
}

/**
 * The colour of every paper shadow, translucent so it reads as a shade of whatever lies under it. It always darkens
 * what it falls on, which is how the reader tells a raised surface from a flat one. Where [YomuColors.ink] is darker
 * than [YomuColors.paper], as by day, it is that ink at 12%. Where ink is lighter, as by night's cream, ink would
 * lighten, so it is a warm near-black at 40%: enough to darken night paper, not so much that it reads as a black slab,
 * and still plain over a white manga page. It follows the palette's colours, not its name, so a retuned night palette
 * keeps the dark tone.
 */
val YomuColors.shadow: Int
    get() = if (Color(ink).luminance() > Color(paper).luminance()) {
        DARK_SHADOW
    } else {
        (ink and 0x00FFFFFF) or (INK_SHADOW_ALPHA shl 24)
    }

/**
 * Draws [elevation]'s shadow behind this element, in [shape] and [colors]. [slide] is how far down, in pixels, the
 * surface itself is moved by a layout inside this modifier, such as a sheet sliding into place, so the shadow moves
 * with it. A [grounded] surface stands on the bottom edge of the screen, as a sheet does, so none of its shadow shows
 * below it.
 */
fun Modifier.paperShadow(
    elevation: PaperElevation,
    shape: Shape,
    colors: YomuColors,
    slide: () -> Float = { 0f },
    grounded: Boolean = false
): Modifier = if (elevation == PaperElevation.Page) this else drawWithCache {
    // Built again only when the size changes; a sliding sheet redraws every frame with the same outline.
    val outline = shape.createOutline(size, layoutDirection, this)
    val color = Color(colors.shadow)
    val right = elevation.shadowX.dp.toPx()
    val down = elevation.shadowY.dp.toPx()
    onDrawBehind {
        val top = slide()
        if (grounded) {
            clipRect(left = -size.width, top = top, right = 2 * size.width, bottom = top + size.height) {
                drawShadow(outline, color, right, top + down)
            }
        } else {
            drawShadow(outline, color, right, top + down)
        }
    }
}

private fun DrawScope.drawShadow(outline: Outline, color: Color, left: Float, top: Float) =
    translate(left = left, top = top) { drawOutline(outline, color) }

/** 12% of 255: the shadow's alpha where ink is darker than paper. */
private const val INK_SHADOW_ALPHA = 0x1F

/** `#0C0A07`, a warm near-black, at 40% (0x66 of 255): the shadow where ink is lighter than paper. */
private const val DARK_SHADOW = 0x660C0A07
