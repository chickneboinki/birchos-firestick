package app.birchos.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EndpointPolicyTest {
    @Test fun movieEmbedsUseFixedProvider() {
        assertEquals("https://player.autoembed.cc/embed/movie/550?autoplay=1", EndpointPolicy.embed("550", true))
    }
    @Test fun episodeEmbedsKeepSeriesSeasonAndEpisode() {
        assertEquals("https://player.autoembed.cc/embed/tv/1399/2/3?autoplay=1", EndpointPolicy.embed("1399:2:3", false))
        assertEquals("https://player.autoembed.cc/embed/tv/1399/1/1?autoplay=1", EndpointPolicy.embed("1399", false))
    }
    @Test fun rejectsArbitraryEmbedURLs() {
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.embed("https://example.com", true) }
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.embed("550:1:1", true) }
    }

    @Test fun movieDirectSourceUsesCorrectIdentity() {
        assertEquals("/api/stream?id=550&type=movie&provider=Super+Barbarian+XVI", EndpointPolicy.streamPath("550", true, "Super Barbarian XVI"))
    }
    @Test fun episodeDirectSourceUsesCorrectIdentity() {
        assertEquals("/api/stream?id=1399&type=tv&provider=Royal+Champion+I&season=2&episode=3", EndpointPolicy.streamPath("1399:2:3", false, "Royal Champion I"))
    }
    @Test fun fallbackNavigationUsesExactHosts() {
        assertEquals(true, EndpointPolicy.allowedEmbedNavigation("https://player.autoembed.cc/embed/movie/550"))
        assertEquals(true, EndpointPolicy.allowedEmbedNavigation("https://vidlink.pro/movie/550"))
        assertEquals(false, EndpointPolicy.allowedEmbedNavigation("https://evil-embed.example/"))
        assertEquals(false, EndpointPolicy.allowedEmbedNavigation("http://player.autoembed.cc/"))
    }
    @Test fun acceptsPublishedHttpsOrigin() {
        assertEquals("https://example.com", EndpointPolicy.origin("https://example.com/"))
    }
    @Test fun rejectsInsecureStreams() {
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.hls("http://example.com/live.m3u8") }
    }
    @Test fun rejectsCredentialsAndPathsInWebsiteAddress() {
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.origin("https://user:password@example.com") }
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.origin("https://example.com/live") }
    }
}
