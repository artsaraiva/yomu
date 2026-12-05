package com.yomu.app.ui.theme

/**
 * What every selection control (switch, radio, slider, segmented choice) is drawn in, on the app's screens and in the
 * reading panel alike. The chosen state is ink: the accent belongs to the 読 mark and a screen's one primary action.
 */
data class ControlColors(
    /** The fill of a chosen state: an on switch's track, the picked segment, a radio's dot, a slider's travelled track. */
    val on: Int,
    /** What sits on that fill: an on switch's thumb, the picked segment's label. */
    val onMark: Int,
    /** The outline or mark of a state that isn't chosen. */
    val off: Int,
    /** The paper a state that isn't chosen is drawn on. */
    val surface: Int,
    /** The line between two segments. */
    val divider: Int,
    /** The label of a choice that isn't picked. */
    val label: Int,
    /** A control that can't be used now. */
    val disabled: Int
)

val YomuColors.controls: ControlColors
    get() = ControlColors(
        on = ink, onMark = paperRaised, off = inkMuted, surface = paperRaised, divider = edge, label = ink,
        disabled = inkMuted and 0x00FFFFFF or DISABLED_ALPHA
    )

/** Material's 38% for a disabled control, in the top byte of a colour. */
private const val DISABLED_ALPHA = 0x61 shl 24

/** The paper switch's measurements in dp; the app's screens and the reading panel draw the same one. */
object PaperSwitchSpec {
    const val WIDTH = 52f
    const val HEIGHT = 32f
    const val OUTLINE = 2f
    const val THUMB_ON = 24f
    const val THUMB_OFF = 16f

    /** The thumb's centre from the track's start, [fraction] of the way from off (0) to on (1). */
    fun thumbCenter(fraction: Float): Float = HEIGHT / 2 + (WIDTH - HEIGHT) * fraction

    /** The thumb grows as it turns on, so the state shows in its size as well as its side. */
    fun thumbDiameter(fraction: Float): Float = THUMB_OFF + (THUMB_ON - THUMB_OFF) * fraction
}

/** The segmented choice's measurements in dp, shared by `PaperSegments` and the reading panel's bar. */
object PaperSegmentsSpec {
    const val CORNER = 12f
    const val OUTLINE = 1f
    const val MIN_HEIGHT = 48f
}
