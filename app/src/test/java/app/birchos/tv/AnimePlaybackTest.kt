package app.birchos.tv

import app.birchos.tv.data.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AnimePlaybackTest {
    @Test fun animeTabSeriesActivatesMegaPlay() {
        val type = AnimePlaybackPolicy.catalogType("anime", "series")
        assertEquals(ContentType.ANIME, type)
        assertTrue(type.isAnime)
        assertFalse(type.isMovie)
    }
    @Test fun animeFilmsKeepMovieCoordinates() {
        val type = AnimePlaybackPolicy.catalogType("anime", "movie")
        assertTrue(type.isAnime)
        assertTrue(type.isMovie)
    }
    @Test fun normalMoviesAndShowsKeepTheirIdentity() {
        assertEquals(ContentType.MOVIE, AnimePlaybackPolicy.catalogType("movies", "movie"))
        assertEquals(ContentType.SERIES, AnimePlaybackPolicy.catalogType("tv", "series"))
    }
    @Test fun dubIsFirstAndBackendSubtitleSrcIsAccepted() {
        val streams = AnimeStreamApi.parseStreams(JSONObject("""{
          "sub":{"url":"https://example.org/sub.m3u8","subtitles":[]},
          "dub":{"url":"https://example.org/dub.m3u8","subtitles":[{"src":"https://example.org/en.vtt","label":"English"}]}
        }"""), "dub")
        assertEquals("dub", streams[0].quality)
        assertEquals("en", streams[0].audioLang)
        assertEquals("https://example.org/en.vtt", streams[0].subtitles.single().url)
        assertEquals("sub", streams[1].quality)
    }
    @Test fun missingDubDoesNotBecomeSubDuringAutomaticRetry() {
        assertFalse(AnimePlaybackPolicy.mayAutoPlay(ContentType.ANIME, "sub", "dub"))
        assertTrue(AnimePlaybackPolicy.mayAutoPlay(ContentType.ANIME, "dub", "dub"))
        assertTrue(AnimePlaybackPolicy.mayAutoPlay(ContentType.ANIME, "sub", "sub"))
    }
    @Test fun nullStreamsAreRejectedAndLegacySubtitleUrlStillWorks() {
        val streams = AnimeStreamApi.parseStreams(JSONObject("""{
          "sub":{"url":null},
          "dub":{"url":"https://example.org/dub.m3u8","subtitles":[{"url":"https://example.org/old.vtt","label":"English"}]}
        }"""), "dub")
        assertEquals(1, streams.size)
        assertEquals("https://example.org/old.vtt", streams.single().subtitles.single().url)
    }
}
