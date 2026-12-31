package io.github.shajed99.straw.browser

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class BlockListTest {
    private val small = BlockList("""
        ! a comment
        [allow]
        cdn.ads.net	/player/*/vast.js	
        ads.net	/one.js	films.org,news.net
        ads.net	^	whole.org
        above.net	/ok/|	
        stats.shop.com		shop.com
        popup:pop.net	/clk;	mail.org
        [popup]
        pop.net
        [block]
        ads.net
        stats.shop.com
        1.2.3.4
        part.above.net
    """.trimIndent().lineSequence())

    private fun BlockList.on(site: String?, url: String) = blocks(url.substringAfter("://").substringBefore('/').substringBefore('?'), url, setOfNotNull(site))

    @Test fun aHostAndWhatIsUnderIt() {
        assertTrue(small.on("site.org", "https://ads.net/x.js"))
        assertTrue(small.on("site.org", "https://a.b.ads.net/x.js"))
        assertTrue(small.on("site.org", "https://1.2.3.4/x.js"))
        for (host in listOf("bads.net", "ads.net.org", "net", "my-ads.net", "2.3.4", "9.2.3.4"))
            assertFalse(host, small.on("site.org", "https://$host/x.js"))
    }

    @Test fun aSiteMayLoadItsOwn() {
        assertFalse(small.on("ads.net", "https://ads.net/x.js"))
        assertFalse(small.on("www.ads.net", "https://img.ads.net/x.js"))
        assertFalse(small.on("www.shop.com", "https://stats.shop.com/x.js"))
        assertTrue(small.on("other.com", "https://stats.shop.com/x.js"))
        assertFalse("nobody knows who asks", small.on(null, "https://ads.net/x.js"))
    }

    @Test fun exceptionsHoldForTheirPathAndSite() {
        assertFalse(small.on("site.org", "https://cdn.ads.net/player/v3/VAST.js?x=1"))
        assertTrue(small.on("site.org", "https://cdn.ads.net/x/player/v3/vast.js"))
        assertTrue(small.on("site.org", "https://ads.net/player/v3/vast.js"))
        assertFalse(small.on("www.films.org", "https://ads.net/one.js"))
        assertTrue(small.on("www.films.org", "https://ads.net/two.js"))
        assertTrue(small.on("site.org", "https://ads.net/one.js"))
        assertFalse(small.on("whole.org", "https://img.ads.net/any"))
        assertFalse(small.on("whole.org", "https://ads.net"))
        assertFalse(small.on("site.org", "https://part.above.net/ok/"))
        assertTrue(small.on("site.org", "https://part.above.net/ok/more"))
    }

    @Test fun pagesHaveTheirOwnList() {
        assertTrue(small.blocksPage("pop.net", "https://pop.net/", setOf("site.org")))
        assertFalse(small.blocksPage("ads.net", "https://ads.net/", setOf("site.org")))
        assertFalse(small.blocks("pop.net", "https://pop.net/", setOf("site.org")))
        assertFalse(small.blocksPage("pop.net", "https://pop.net/clk;1", setOf("mail.org")))
        assertTrue(small.blocksPage("pop.net", "https://pop.net/other", setOf("mail.org")))
    }

    /** The real list, so a new version that lost its parts or blocks what players need is noticed. */
    @Test fun theListInTheApp() {
        val file = File("src/main/assets/blocklist.txt")
        val real = file.bufferedReader().useLines { BlockList(it) }
        assertTrue(file.readLines().size > 80_000)
        for (host in listOf("securepubads.g.doubleclick.net", "www.google-analytics.com", "ads.exoclick.com", "www.googletagmanager.com"))
            assertTrue(host, real.on("site.org", "https://$host/x.js"))
        assertTrue(real.blocksPage("www.popads.net", "https://www.popads.net/", setOf("site.org")))
        // Google's player for adverts in videos and in live streams, and the hosts of well-known players.
        for (host in listOf("imasdk.googleapis.com", "dai.google.com", "googlevideo.com", "www.youtube.com", "i.ytimg.com", "dmcdn.net",
            "geo.dailymotion.com", "player.vimeo.com", "vod-progressive.akamaized.net", "v.redd.it", "video.twimg.com", "cdn.jwplayer.com",
            "content.jwplatform.com", "players.brightcove.net", "edge.api.brightcove.com", "stream.mux.com", "cdn.plyr.io", "vjs.zencdn.net",
            "cdn.jsdelivr.net", "cdnjs.cloudflare.com", "ajax.googleapis.com", "fonts.gstatic.com", "www.google.com", "accounts.google.com",
            "challenges.cloudflare.com", "www.gstatic.com", "github.com", "streamable.com", "rumble.com", "archive.org"))
            assertFalse(host, real.on("site.org", "https://$host/x.js") || real.blocksPage(host, "https://$host/", setOf("site.org")))
        assertFalse("a site's own file", real.on("www.telerama.fr", "https://cmp.telerama.fr/js/telerama.min.js"))
        assertTrue(real.on("site.org", "https://cd.connatix.com/x.js"))
        assertFalse("everywhere but here", real.on("www.deadline.com", "https://cd.connatix.com/x.js"))
        assertFalse(real.on("site.org", "https://m.stripe.com/6"))
        assertFalse("an exception for the host above", real.on("www.history.com", "https://ad.doubleclick.net/ddm/x.gif"))
        assertFalse("an exception from the list", real.on("www.cbsnews.com", "https://pubads.g.doubleclick.net/ssai/x"))
    }
}
