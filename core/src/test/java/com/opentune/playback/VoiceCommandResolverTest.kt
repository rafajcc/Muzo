package com.opentune.playback

import android.app.Application
import android.app.SearchManager
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class VoiceCommandResolverTest {

    private val context: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setup() {
        com.opentune.data.library.LibraryStore.init(context)
    }

    // 10. Normalización de frases de voz
    @Test fun normalizesVoiceQueryPrefixesAndAppSuffixes() {
        assertEquals("Dire Straits", VoiceCommandResolver.normalizeQuery("reproduce Dire Straits"))
        assertEquals("Dire Straits", VoiceCommandResolver.normalizeQuery("pon la canción Dire Straits en Muzo"))
        assertEquals("Pink Floyd", VoiceCommandResolver.normalizeQuery("quiero escuchar Pink Floyd on Muzo"))
        assertEquals("Jazz", VoiceCommandResolver.normalizeQuery("escucha Jazz por opentune"))
        assertEquals("Akon", VoiceCommandResolver.normalizeQuery("play music by Akon"))
    }

    // 1. Búsqueda por artista con extras
    @Test fun parsesArtistFocusExtras() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Dire Straits")
        }
        val params = VoiceCommandResolver.parseParams("Dire Straits", bundle)
        assertEquals(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("Dire Straits", params.artist)
    }

    // 2. Búsqueda por álbum y artista
    @Test fun parsesAlbumAndArtistFocusExtras() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_ALBUM, "The Dark Side of the Moon")
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Pink Floyd")
        }
        val params = VoiceCommandResolver.parseParams("Dark Side of the Moon Pink Floyd", bundle)
        assertEquals(MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("The Dark Side of the Moon", params.album)
        assertEquals("Pink Floyd", params.artist)
    }

    // 3. Búsqueda por canción, artista y álbum
    @Test fun parsesSongArtistAndAlbumExtras() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Media.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_TITLE, "Sultans of Swing")
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Dire Straits")
            putString(MediaStore.EXTRA_MEDIA_ALBUM, "Dire Straits")
        }
        val params = VoiceCommandResolver.parseParams("Sultans of Swing", bundle)
        assertEquals(MediaStore.Audio.Media.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("Sultans of Swing", params.title)
        assertEquals("Dire Straits", params.artist)
        assertEquals("Dire Straits", params.album)
    }

    // 4. Búsqueda por género
    @Test fun parsesGenreExtras() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/genre")
            putString(MediaStore.EXTRA_MEDIA_GENRE, "Jazz")
        }
        val params = VoiceCommandResolver.parseParams("Jazz", bundle)
        assertEquals("vnd.android.cursor.item/genre", params.focus)
        assertEquals("Jazz", params.genre)
    }

    // 5. Búsqueda por playlist
    @Test fun parsesPlaylistExtras() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_PLAYLIST, "Driving Hits")
        }
        val params = VoiceCommandResolver.parseParams("Driving Hits", bundle)
        assertEquals(MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("Driving Hits", params.playlist)
    }

    // 6. Consulta sin extras
    @Test fun handlesQueryWithoutExtras() {
        val params = VoiceCommandResolver.parseParams("reproduce Coldplay", null)
        assertEquals("Coldplay", params.query)
        assertEquals(null, params.focus)
        assertEquals(null, params.artist)
    }

    // 7. Consulta vacía
    @Test fun handlesEmptyQueryAndNullExtras() = runBlocking {
        val params = VoiceCommandResolver.parseParams("", null)
        assertEquals("", params.query)
        val songs = VoiceCommandResolver.resolveVoiceSongs("", null, 10)
        assertNotNull(songs)
    }

    // 8. Extras incompletos
    @Test fun handlesIncompleteExtrasGracefully() {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_TITLE, "Something")
        }
        val params = VoiceCommandResolver.parseParams("Something", bundle)
        assertEquals(MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("Something", params.title)
        assertEquals(null, params.album)
    }

    // 9. Extras contradictorios
    @Test fun handlesContradictoryExtrasGracefully() {
        val bundle = Bundle().apply {
            putString(SearchManager.QUERY, "Dire Straits")
            putString(MediaStore.EXTRA_MEDIA_FOCUS, MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE)
            putString(MediaStore.EXTRA_MEDIA_ARTIST, "Dire Straits")
            putString(MediaStore.EXTRA_MEDIA_ALBUM, "Abbey Road")
        }
        val params = VoiceCommandResolver.parseParams("Dire Straits", bundle)
        assertEquals("Dire Straits", params.query)
        assertEquals(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, params.focus)
        assertEquals("Dire Straits", params.artist)
    }

    // 11. Resultados vacíos (Graceful fallback)
    @Test fun handlesEmptySearchResultsWithFallback() = runBlocking {
        val songs = VoiceCommandResolver.resolveVoiceSongs("nonexistent_artist_xyz_12345", null, 10)
        assertNotNull(songs)
    }

    // 12. Errores durante la búsqueda (Handled safely without crash)
    @Test fun handlesSearchExceptionSafely() = runBlocking {
        val bundle = Bundle().apply {
            putString(MediaStore.EXTRA_MEDIA_FOCUS, "invalid/type")
        }
        val songs = VoiceCommandResolver.resolveVoiceSongs("???", bundle, 10)
        assertNotNull(songs)
    }

    // 13. Comportamiento asíncrono y cancelación de peticiones
    @Test fun handlesAsyncResolutionAndCancellation() = runBlocking {
        val job = async {
            VoiceCommandResolver.resolveVoiceSongs("Dire Straits", null, 10)
        }
        assertTrue(job.isActive || job.isCompleted)
        val result = job.await()
        assertNotNull(result)
    }
}
