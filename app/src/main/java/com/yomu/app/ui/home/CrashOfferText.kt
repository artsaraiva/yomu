package com.yomu.app.ui.home

import android.content.res.Resources
import com.yomu.app.R
import com.yomu.app.service.CrashCause
import com.yomu.app.service.CrashOffer
import com.yomu.core.toFileSizeString

/** What happened to Yomu last time, naming the model that closed it (#594). */
internal fun crashMessage(resources: Resources, offer: CrashOffer): String = when (offer.cause) {
    CrashCause.LOADING -> resources.getString(R.string.home_crash_while_loading, offer.crashed.name)
    CrashCause.LOW_MEMORY -> resources.getString(R.string.home_crash_low_memory, offer.crashed.name)
}

/** The smaller model offered and the download it needs, or that Yomu has none to offer. */
internal fun crashOfferDetail(resources: Resources, offer: CrashOffer): String {
    val switchTo = offer.switchTo ?: return resources.getString(R.string.home_crash_no_smaller_model)
    if (offer.downloadBytes <= 0) return resources.getString(R.string.home_crash_smaller_model, switchTo.name)
    return resources.getString(R.string.home_crash_smaller_model_download, switchTo.name, offer.downloadBytes.toFileSizeString())
}
