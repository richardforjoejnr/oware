package com.richardforjoe.oware.game

import java.net.URLEncoder

/**
 * Web pages the app links to (leluoware.com). The twin of the iOS `Links.swift`, with the Play
 * listing where iOS has the App Store's review page.
 */
object Links {
    /** The privacy policy must be reachable inside the app, not only on the store page. */
    const val PRIVACY = "https://leluoware.com/lelu-oware/privacy"
    const val SUPPORT = "https://leluoware.com/lelu-oware/support"

    /** Newsletter sign-up lives on the website so the app never asks for an email address. */
    const val NEWSLETTER = "https://leluoware.com/lelu-oware/newsletter"

    /** The address on the support page (docs/lelu-oware/support.md). */
    const val SUPPORT_EMAIL = "trendnestorg34@gmail.com"

    /** Feedback: the Play listing, where a review is written, or an email when the app's id on Play is unknown. */
    fun feedback(playStoreID: String?, version: String = "?", build: String = "?", system: String = "Android", device: String = "phone"): String =
        writeReview(playStoreID) ?: feedbackEmail(version, build, system, device)

    /** Feedback by email, with the version and phone already written in so a reply can help. */
    fun feedbackEmail(version: String, build: String, system: String, device: String): String {
        fun encoded(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")
        val body = "\n\n\n—\nLelu Oware $version ($build) · $device · $system"
        return "mailto:$SUPPORT_EMAIL?subject=${encoded("Lelu Oware feedback")}&body=${encoded(body)}"
    }

    /**
     * The app's page on Google Play, where a review is written, from `PLAY_STORE_ID` (the build
     * setting; the app's id once it is on Play). Null while the id is empty or is not an id, which
     * hides the Rate button, as the iOS one is hidden until `APP_STORE_ID` is set.
     */
    fun writeReview(playStoreID: String?): String? {
        val id = playStoreID?.trim().orEmpty()
        if (!Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+").matches(id)) return null
        return "https://play.google.com/store/apps/details?id=$id"
    }
}
