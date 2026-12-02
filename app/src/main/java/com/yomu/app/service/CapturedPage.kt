package com.yomu.app.service

import android.graphics.Bitmap
import com.yomu.app.overlay.OverlayBounds

/** A captured screen with the regions no bubble of the reader's is in, and its fingerprint over the rest. */
data class CapturedPage(val bitmap: Bitmap, val ignored: List<OverlayBounds>, override val fingerprint: PageFingerprint) : SettledFrame
