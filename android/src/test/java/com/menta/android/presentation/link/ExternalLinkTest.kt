package com.menta.android.presentation.link

import android.content.ActivityNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalLinkTest {

    @Test
    fun `returns true when the link starts`() {
        assertTrue(openExternalLink("https://example.com/a") { })
    }

    @Test
    fun `passes the url to the starter untouched`() {
        val received = mutableListOf<String>()

        openExternalLink("https://example.com/a?b=c#d") { received += it }

        assertEquals(listOf("https://example.com/a?b=c#d"), received)
    }

    @Test
    fun `returns false without propagating when there is no browser`() {
        val opened = openExternalLink("https://example.com/a") { throw ActivityNotFoundException() }

        assertFalse(opened)
    }

    @Test
    fun `does not swallow unrelated failures`() {
        val result = runCatching {
            openExternalLink("https://example.com/a") { throw IllegalStateException("boom") }
        }

        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }
}
