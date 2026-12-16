package app.birchos.tv
import app.birchos.tv.data.AudioLanguages
import app.birchos.tv.data.NativeVodStream
import app.birchos.tv.data.VodApi
import java.util.concurrent.Callable
import org.junit.Assert.*
import org.junit.Test
class AudioLanguagesTest {
    @Test fun namesCodesAndMissingAudio() {
        assertEquals(listOf("en", "hi", "es", "fr"), AudioLanguages.advertised("English / Hindi", "[\"es\",\"fr\"]", "eng"))
        assertEquals(emptyList<String>(), AudioLanguages.advertised("1080p", "multi", "unknown", "DTS"))
    }
    @Test fun everySourceContributesDistinctLanguages() {
        assertEquals(mapOf("en" to listOf(0, 2), "hi" to listOf(1), "es" to listOf(2)), AudioLanguages.choices(listOf(listOf("eng"), listOf("Hindi"), listOf("en", "es", "es"))))
    }
    @Test fun languageSelectionUsesMatchingSource() {
        assertEquals(2, AudioLanguages.preferredSource(listOf(0, 2), 2))
        assertEquals(1, AudioLanguages.preferredSource(listOf(1), 0))
        assertEquals(null, AudioLanguages.preferredSource(emptyList(), 0))
    }
    @Test fun hlsAudioDoesNotIncludeSubtitleLanguages() {
        val text = """#EXTM3U
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="English, Stereo",LANGUAGE="eng",URI="en.m3u8"
#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="a",NAME="Hindi",LANGUAGE="hi",URI="hi.m3u8"
#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="s",NAME="French",LANGUAGE="fr",URI="fr.m3u8"
"""
        assertEquals(listOf("en", "hi"), AudioLanguages.playlistLanguages(text))
    }
    @Test fun fastSourcePublishesBeforeDelayedLanguageAndDelayedLanguageSurvives() {
        val start = System.nanoTime()
        var firstMs = -1L
        val result = VodApi.collect(listOf(
            Callable { listOf(NativeVodStream("https://example.org/en.mp4", "video/mp4", audioLanguages = listOf("en"))) },
            Callable { Thread.sleep(1800); listOf(NativeVodStream("https://example.org/es.mp4", "video/mp4", audioLanguages = listOf("es"))) }
        )) { streams, _ -> if (streams.isNotEmpty() && firstMs < 0) firstMs = (System.nanoTime() - start) / 1_000_000 }
        assertTrue("Do not wait for delayed provider to start", firstMs in 0..1500)
        assertEquals(setOf("en", "es"), result.flatMap { it.audioLanguages }.toSet())
    }
}
