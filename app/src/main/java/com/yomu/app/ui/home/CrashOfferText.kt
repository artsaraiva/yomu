package com.yomu.app.ui.home

import com.yomu.app.service.CrashCause
import com.yomu.app.service.CrashOffer
import com.yomu.core.toFileSizeString

/** What happened to Yomu last time, naming the model that closed it (#594). */
internal fun crashMessage(offer: CrashOffer): String = when (offer.cause) {
    CrashCause.LOADING -> "Yomu closed while loading ${offer.crashed.name}."
    CrashCause.LOW_MEMORY -> "Yomu closed because ${offer.crashed.name} needed more memory than this phone had free."
}

/** The smaller model offered and the download it needs, or that Yomu has none to offer. */
internal fun crashOfferDetail(offer: CrashOffer): String {
    val switchTo = offer.switchTo ?: return "Yomu has no smaller model to recommend."
    val download = if (offer.downloadBytes > 0) " It downloads ${offer.downloadBytes.toFileSizeString()} first." else ""
    return "${switchTo.name} needs less memory.$download"
}
