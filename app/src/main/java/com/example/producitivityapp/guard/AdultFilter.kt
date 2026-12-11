package com.example.producitivityapp.guard

/**
 * Decides whether what a browser's address bar shows is an adult site (or an adult search).
 * Pure and offline: nothing is looked up or sent anywhere.
 */
object AdultFilter {
    /** Browsers whose address bar the lock service reads, with the view ids of that bar. */
    val urlBarIds: Map<String, List<String>> = mapOf(
        "com.android.chrome" to listOf("url_bar", "search_box_text"),
        "com.chrome.beta" to listOf("url_bar"),
        "com.chrome.dev" to listOf("url_bar"),
        "com.brave.browser" to listOf("url_bar"),
        "com.microsoft.emmx" to listOf("url_bar"),
        "com.kiwibrowser.browser" to listOf("url_bar"),
        "com.vivaldi.browser" to listOf("url_bar"),
        "com.sec.android.app.sbrowser" to listOf("location_bar_edit_text", "custom_tab_toolbar_url_bar_text"),
        "org.mozilla.firefox" to listOf("mozac_browser_toolbar_url_view", "url_bar_title", "mozac_browser_toolbar_edit_url_view"),
        "org.mozilla.focus" to listOf("mozac_browser_toolbar_url_view", "display_url"),
        "com.opera.browser" to listOf("url_field"),
        "com.opera.mini.native" to listOf("url_field"),
        "com.duckduckgo.mobile.android" to listOf("omnibarTextInput"),
        "com.mi.globalbrowser" to listOf("url"),
        "com.UCMobile.intl" to listOf("titlebar_url"),
    )

    /** Well-known adult domains (any subdomain matches too). */
    private val domains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com", "redtube.com", "youporn.com", "tube8.com",
        "spankbang.com", "eporner.com", "beeg.com", "porn.com", "youjizz.com", "motherless.com", "hqporner.com",
        "txxx.com", "upornia.com", "tnaflix.com", "drtuber.com", "sunporno.com", "porntrex.com", "fapello.com",
        "onlyfans.com", "fansly.com", "chaturbate.com", "stripchat.com", "bongacams.com", "livejasmin.com", "cam4.com",
        "myfreecams.com", "camsoda.com", "brazzers.com", "realitykings.com", "bangbros.com", "naughtyamerica.com",
        "nhentai.net", "e-hentai.org", "exhentai.org", "hanime.tv", "rule34.xxx", "rule34.paheal.net", "gelbooru.com",
        "e621.net", "hentaihaven.xxx", "literotica.com", "xxxbunker.com", "pornpics.com", "imagefap.com", "erome.com",
        "redgifs.com", "thothub.to", "coomer.su", "kemono.su", "f95zone.to",
    )

    /** Words that only ever mean adult content, in a domain or a search. */
    private val keywords = listOf(
        "porn", "hentai", "xxx", "nsfw", "xvideo", "xnxx", "onlyfans", "nude", "nudes", "milf", "camgirl", "sexcam",
        "rule34", "erotic", "boobs", "pussy", "blowjob", "gangbang", "fetish", "stripchat", "chaturbate", "brazzers",
    )

    /** The site's host in what the address bar shows, if it looks like a web address. */
    fun host(text: String): String? {
        val t = text.trim().lowercase()
        if (t.isEmpty() || ' ' in t) return null
        val noScheme = t.substringAfter("://")
        val h = noScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':').removePrefix("www.").removePrefix("m.")
        return h.takeIf { '.' in it }
    }

    /** True if [text] (an address or a search typed in the bar) is adult content. */
    fun isBlocked(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val t = text.lowercase()
        val h = host(t)
        if (h != null) {
            if (domains.any { h == it || h.endsWith(".$it") }) return true
            if (h.endsWith(".xxx") || h.endsWith(".porn") || h.endsWith(".adult") || h.endsWith(".sex")) return true
        }
        // Searches and paths: whole-word-ish keyword checks (letters around it break the match).
        val words = Regex("[a-z0-9]+").findAll(t).map { it.value }.toList()
        return words.any { w -> keywords.any { k -> w == k || (k.length >= 5 && w.contains(k)) || w.startsWith("porn") } }
    }
}
