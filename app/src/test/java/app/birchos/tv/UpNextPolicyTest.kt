package app.birchos.tv
import app.birchos.tv.player.UpNextPolicy
import org.junit.Assert.*
import org.junit.Test
class UpNextPolicyTest {
    @Test fun finalNinetySecondsOnly() {
        val p = UpNextPolicy()
        assertFalse(p.visible(true, 509_999, 600_000)); assertTrue(p.visible(true, 510_000, 600_000))
        assertFalse(p.visible(false, 590_000, 600_000)); assertFalse(p.visible(true, 20_000, 0))
    }
    @Test fun countdownFollowsPlaybackClock() {
        val p = UpNextPolicy()
        assertEquals(90L, p.seconds(510_000, 600_000)); assertEquals(90L, p.seconds(510_000, 600_000))
        assertEquals(1L, p.seconds(599_999, 600_000))
    }
    @Test fun cancelStopsEndOfEpisodeAdvance() {
        val p = UpNextPolicy(); p.dismiss()
        assertFalse(p.visible(true, 580_000, 600_000)); assertFalse(p.advance(true, true, 600_000, 600_000))
        p.reset(); assertTrue(p.advance(true, true, 600_000, 600_000))
    }
    @Test fun finaleAndAutoPlayOffDoNotAdvance() {
        val p = UpNextPolicy()
        assertFalse(p.advance(false, true, 600_000, 600_000)); assertFalse(p.advance(true, false, 600_000, 600_000))
        assertFalse(p.advance(true, true, 599_000, 600_000)); assertTrue(p.advance(true, true, 600_000, 600_000))
    }
    @Test fun preparedStreamsMatchEpisodeAudioAndExpiry() {
        assertTrue(UpNextPolicy.usable("ep2|dub", "ep2|dub", 119_999))
        assertFalse(UpNextPolicy.usable("ep2|dub", "ep2|sub", 10))
        assertFalse(UpNextPolicy.usable("ep2|dub", "ep3|dub", 10))
        assertFalse(UpNextPolicy.usable("ep2|dub", "ep2|dub", 120_001))
    }
    @Test fun introButtonOpeningWindowOnly() {
        assertTrue(UpNextPolicy.introVisible(true, false, 20_000, 600_000, 90_000))
        assertFalse(UpNextPolicy.introVisible(true, true, 20_000, 600_000, 90_000))
        assertFalse(UpNextPolicy.introVisible(true, false, 90_000, 600_000, 90_000))
        assertFalse(UpNextPolicy.introVisible(false, false, 20_000, 600_000, 90_000))
        assertFalse(UpNextPolicy.introVisible(true, false, 20_000, 120_000, 90_000))
    }
}
