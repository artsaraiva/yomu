package com.yomu.app.service

/**
 * Whether a region drawn on a frame fingerprinted [frozen], under [settings], joins [lastPage] rather than being drawn
 * alone (#579): the frame must show the last page's screen by page recall's strict test, and every setting must match,
 * so a joined page never mixes two languages or two models.
 */
fun joinsLastPage(frozen: PageFingerprint, settings: PageSettings, lastPage: PageRecord?): Boolean =
    lastPage != null && lastPage.settings == settings && lastPage.fingerprint.matches(frozen)
