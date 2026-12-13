package com.yomu.app.ui.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.yomu.app.R
import com.yomu.ml.ConnectFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Providers screen names each failure in its own words (#489). */
@RunWith(RobolectricTestRunner::class)
class ProvidersMessagesTest {
    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    @Test
    fun `each Connect failure and the unsaved key has its own message`() {
        val messages = ConnectFailure.entries.map { connectFailureMessage(resources, it) } + resources.getString(R.string.translator_server_key_not_saved)

        assertEquals(messages.size, messages.distinct().size)
        assertTrue(messages.none(String::isBlank))
    }

    @Test
    fun `the address-not-allowed message says the address needs https`() {
        assertTrue(connectFailureMessage(resources, ConnectFailure.HTTPS_REQUIRED).contains("https://"))
    }
}
