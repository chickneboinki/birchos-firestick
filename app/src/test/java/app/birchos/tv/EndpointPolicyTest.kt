package app.birchos.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EndpointPolicyTest {
    @Test fun movieEmbedsUseFixedProvider() {
        assertEquals("https://framextv.cc/embed/550?autoplay=1", EndpointPolicy.embed("550", true))
    }
    @Test fun episodeEmbedsKeepSeriesSeasonAndEpisode() {
        assertEquals("https://framextv.cc/embed/tv/1399/2/3?autoplay=1", EndpointPolicy.embed("1399:2:3", false))
        assertEquals("https://framextv.cc/embed/tv/1399/1/1?autoplay=1", EndpointPolicy.embed("1399", false))
    }
    @Test fun rejectsArbitraryEmbedURLs() {
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.embed("https://example.com", true) }
        assertThrows(IllegalArgumentException::class.java) { EndpointPolicy.embed("550:1:1", true) }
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
