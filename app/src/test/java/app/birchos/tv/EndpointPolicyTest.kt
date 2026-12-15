package app.birchos.tv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class EndpointPolicyTest {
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
