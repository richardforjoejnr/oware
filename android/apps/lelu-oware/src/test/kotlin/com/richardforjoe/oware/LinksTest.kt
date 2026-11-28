package com.richardforjoe.oware

import com.richardforjoe.oware.game.Links
import java.net.URI
import java.net.URLDecoder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Rate opens the app's page on Google Play, and is hidden until the app's id there is known. The
 * twin of the iOS `LinksTests` and `FeedbackLinkTests`, with Play where iOS has the App Store.
 * Their two tests that Game Center and tips are off have no twin: Android has neither.
 */
class LinksTest {
    @Test
    fun `a Play id makes the listing link`() {
        assertEquals("https://play.google.com/store/apps/details?id=com.richardforjoe.oware", Links.writeReview("com.richardforjoe.oware"))
    }

    @Test
    fun `no id means no link`() {
        assertNull(Links.writeReview(null))
        assertNull(Links.writeReview(""))
        assertNull(Links.writeReview("  "))
    }

    @Test
    fun `an unset build setting is not an id`() {
        assertNull(Links.writeReview("\$(PLAY_STORE_ID)"))
        assertNull(Links.writeReview("\${PLAY_STORE_ID}"))
        assertNull(Links.writeReview("null"))
        assertNull(Links.writeReview("com.richardforjoe.oware&referrer=x"), "nothing but an id goes into the link")
    }

    @Test
    fun `the feedback email goes to the support address`() {
        val url = URI(Links.feedbackEmail(version = "1.0.1", build = "202610301200", system = "Android 16", device = "Pixel 9"))
        assertEquals("mailto", url.scheme)
        val (address, query) = url.rawSchemeSpecificPart.split("?", limit = 2)
        assertEquals("trendnestorg34@gmail.com", address)
        val parts = query.split("&").associate { it.substringBefore("=") to URLDecoder.decode(it.substringAfter("="), "UTF-8") }
        assertEquals("Lelu Oware feedback", parts["subject"])
        val body = parts.getValue("body")
        assertTrue("1.0.1 (202610301200)" in body, "the version, to tell builds apart")
        assertTrue("Android 16" in body)
        assertTrue("Pixel 9" in body)
        assertFalse("+" in query, "spaces are written %20, which every mail app reads")
    }

    @Test
    fun `feedback goes to the Play listing`() {
        assertEquals("https://play.google.com/store/apps/details?id=com.richardforjoe.oware", Links.feedback("com.richardforjoe.oware"))
    }

    @Test
    fun `without a Play id feedback is an email`() {
        assertTrue(Links.feedback(null).startsWith("mailto:"))
        assertTrue(Links.feedback("\$(PLAY_STORE_ID)").startsWith("mailto:"))
    }

    /** Not in the iOS tests: the pages Settings links to are the iOS app's. */
    @Test
    fun `the pages are the ones the iOS app links to`() {
        val swift = TestSupport.ios("Oware/Sources/Support/Links.swift").readText()
        for (link in listOf(Links.PRIVACY, Links.SUPPORT, Links.NEWSLETTER, Links.SUPPORT_EMAIL)) assertTrue("\"$link\"" in swift, link)
    }
}
