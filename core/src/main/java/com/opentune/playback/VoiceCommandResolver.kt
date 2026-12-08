package com.opentune.playback

import android.app.SearchManager
import android.os.Bundle
import android.provider.MediaStore
import com.opentune.data.MusicRepository
import com.opentune.data.history.History
import com.opentune.data.library.LibraryStore
import com.opentune.data.model.BrowseType
import com.opentune.data.model.SearchFilter
import com.opentune.data.model.SearchResult
import com.opentune.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Structured voice command parser and resolver for Android Auto and Google Assistant/Gemini.
 * Parses Media3 request metadata extras (e.g., EXTRA_MEDIA_FOCUS, EXTRA_MEDIA_ARTIST,
 * EXTRA_MEDIA_ALBUM, EXTRA_MEDIA_TITLE), normalizes query text, and resolves searches
 * asynchronously without blocking the media session callbacks.
 */
object VoiceCommandResolver {

    /** Structured input parsed from intent/request metadata extras. */
    data class RequestParams(
        val query: String,
        val focus: String?,
        val artist: String?,
        val album: String?,
        val title: String?,
        val genre: String?,
        val playlist: String?,
    )

    /**
     * Normalizes free-form voice query text by removing common action filler prefixes and app name suffixes.
     */
    fun normalizeQuery(rawQuery: String): String {
        var q = rawQuery.trim()
        if (q.isEmpty()) return ""

        val lower = q.lowercase()
        val prefixes = listOf(
            "quiero escuchar a ", "quiero escuchar ", "escuchar ", "escucha ",
            "reproducir ", "reproduce ", "pon la canción ", "pon la cancion ",
            "pon el álbum ", "pon el album ", "pon el disco ", "pon a ", "pon ",
            "poner ", "play song ", "play album ", "play music by ", "play artist ",
            "play ", "listen to ",
        )
        for (prefix in prefixes) {
            if (lower.startsWith(prefix)) {
                q = q.substring(prefix.length).trim()
                break
            }
        }

        val lowerSuffix = q.lowercase()
        val suffixes = listOf(
            " en muzo", " en opentune", " por muzo", " por opentune",
            " on muzo", " on opentune", " with muzo", " with opentune",
        )
        for (suffix in suffixes) {
            if (lowerSuffix.endsWith(suffix)) {
                q = q.substring(0, q.length - suffix.length).trim()
                break
            }
        }

        return q
    }

    /**
     * Parses structured parameters from raw query string and extras Bundle.
     */
    fun parseParams(rawQuery: String?, extras: Bundle?): RequestParams {
        val raw = rawQuery.orEmpty()
        val queryFromExtras = extras?.getString(SearchManager.QUERY)?.takeIf { it.isNotBlank() }
        val effectiveRawQuery = queryFromExtras ?: raw
        val normalized = normalizeQuery(effectiveRawQuery)

        val focus = extras?.getString(MediaStore.EXTRA_MEDIA_FOCUS)?.takeIf { it.isNotBlank() }
        val artist = extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)?.takeIf { it.isNotBlank() }
        val album = extras?.getString(MediaStore.EXTRA_MEDIA_ALBUM)?.takeIf { it.isNotBlank() }
        val title = extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)?.takeIf { it.isNotBlank() }
        val genre = extras?.getString(MediaStore.EXTRA_MEDIA_GENRE)?.takeIf { it.isNotBlank() }
        val playlist = extras?.getString(MediaStore.EXTRA_MEDIA_PLAYLIST)?.takeIf { it.isNotBlank() }

        return RequestParams(
            query = normalized,
            focus = focus,
            artist = artist,
            album = album,
            title = title,
            genre = genre,
            playlist = playlist,
        )
    }

    /**
     * Resolves a voice command asynchronously into a list of playable Songs.
     */
    suspend fun resolveVoiceSongs(
        rawQuery: String?,
        extras: Bundle?,
        maxSongs: Int = 100,
    ): List<Song> = withContext(Dispatchers.IO) {
        runCatching {
            val params = parseParams(rawQuery, extras)

            if (params.query.isBlank() && params.artist == null && params.album == null &&
                params.title == null && params.genre == null && params.playlist == null
            ) {
                // Empty query: fallback to recent history or liked songs
                return@runCatching resolveGenericFallback(maxSongs)
            }

            when {
                // Artist Focus
                params.focus == MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE || (params.artist != null && params.album == null && params.title == null) -> {
                    val artistTarget = params.artist ?: params.query
                    resolveArtist(artistTarget, maxSongs)
                }

                // Album Focus
                params.focus == MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE || params.album != null -> {
                    val albumTarget = params.album ?: params.query
                    resolveAlbum(albumTarget, params.artist, maxSongs)
                }

                // Song Focus
                params.focus == MediaStore.Audio.Media.ENTRY_CONTENT_TYPE || params.title != null -> {
                    val titleTarget = params.title ?: params.query
                    resolveSong(titleTarget, params.artist, params.album, maxSongs)
                }

                // Genre Focus
                params.focus == "vnd.android.cursor.item/genre" || params.genre != null -> {
                    val genreTarget = params.genre ?: params.query
                    resolveGenre(genreTarget, maxSongs)
                }

                // Playlist Focus
                params.focus == MediaStore.Audio.Playlists.ENTRY_CONTENT_TYPE || params.playlist != null -> {
                    val playlistTarget = params.playlist ?: params.query
                    resolvePlaylist(playlistTarget, maxSongs)
                }

                // Unspecified focus / Fallback text query
                else -> {
                    resolveTextQuery(params.query, maxSongs)
                }
            }
        }.getOrElse { e ->
            com.opentune.data.DebugLog.w("VoiceCommandResolver", "Voice resolution failed", e)
            resolveGenericFallback(maxSongs)
        }.ifEmpty {
            resolveGenericFallback(maxSongs)
        }
    }

    fun resolveGenericFallback(maxSongs: Int): List<Song> {
        val recents = History.recents(History.records.value, maxSongs)
        if (recents.isNotEmpty()) return recents
        val liked = LibraryStore.liked.value.map { it.toSong() }
        if (liked.isNotEmpty()) return liked.shuffled().take(maxSongs)
        return emptyList()
    }

    private suspend fun resolveArtist(artistName: String, maxSongs: Int): List<Song> {
        val searchResults = MusicRepository.search(artistName, SearchFilter.ARTISTS)
            .ifEmpty { MusicRepository.search(artistName, SearchFilter.ALL) }

        val artistBrowse = searchResults.filterIsInstance<SearchResult.Browse>()
            .firstOrNull { MusicRepository.typeOf(it.item.browseId) == BrowseType.ARTIST }

        if (artistBrowse != null) {
            val page = MusicRepository.artist(artistBrowse.item.browseId)
            if (page.songs.isNotEmpty()) {
                return page.songs.take(maxSongs)
            }
        }

        return MusicRepository.search(artistName, SearchFilter.SONGS)
            .mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
            .take(maxSongs)
    }

    private suspend fun resolveAlbum(albumName: String, artistName: String?, maxSongs: Int): List<Song> {
        val searchQuery = if (!artistName.isNullOrBlank()) "$albumName $artistName" else albumName
        val searchResults = MusicRepository.search(searchQuery, SearchFilter.ALBUMS)
            .ifEmpty { MusicRepository.search(searchQuery, SearchFilter.ALL) }

        val albumBrowse = searchResults.filterIsInstance<SearchResult.Browse>()
            .firstOrNull { MusicRepository.typeOf(it.item.browseId) == BrowseType.ALBUM }

        if (albumBrowse != null) {
            val collection = MusicRepository.collection(albumBrowse.item.browseId)
            if (collection.songs.isNotEmpty()) {
                return collection.songs.take(maxSongs)
            }
        }

        return MusicRepository.search(searchQuery, SearchFilter.SONGS)
            .mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
            .take(maxSongs)
    }

    private suspend fun resolveSong(title: String, artistName: String?, albumName: String?, maxSongs: Int): List<Song> {
        val queryParts = listOfNotNull(title, artistName, albumName).filter { it.isNotBlank() }
        val searchQuery = queryParts.joinToString(" ")
        val results = MusicRepository.search(searchQuery, SearchFilter.SONGS)
            .ifEmpty { MusicRepository.search(searchQuery, SearchFilter.ALL) }

        val songs = results.mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
        if (songs.isNotEmpty()) {
            return songs.take(maxSongs)
        }
        return emptyList()
    }

    private suspend fun resolveGenre(genre: String, maxSongs: Int): List<Song> {
        val results = MusicRepository.search("$genre music", SearchFilter.ALL)
            .ifEmpty { MusicRepository.search(genre, SearchFilter.ALL) }

        val songs = results.mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
        return songs.take(maxSongs)
    }

    private suspend fun resolvePlaylist(playlistName: String, maxSongs: Int): List<Song> {
        val results = MusicRepository.search(playlistName, SearchFilter.PLAYLISTS)
            .ifEmpty { MusicRepository.search(playlistName, SearchFilter.ALL) }

        val browseItem = results.filterIsInstance<SearchResult.Browse>()
            .firstOrNull { MusicRepository.typeOf(it.item.browseId) == BrowseType.PLAYLIST }

        if (browseItem != null) {
            val collection = MusicRepository.collection(browseItem.item.browseId)
            if (collection.songs.isNotEmpty()) {
                return collection.songs.take(maxSongs)
            }
        }

        return results.mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
            .take(maxSongs)
    }

    private suspend fun resolveTextQuery(query: String, maxSongs: Int): List<Song> {
        val allResults = MusicRepository.search(query, SearchFilter.ALL)
        if (allResults.isEmpty()) return emptyList()

        val firstResult = allResults.first()
        if (firstResult is SearchResult.Browse) {
            val browseId = firstResult.item.browseId
            when (MusicRepository.typeOf(browseId)) {
                BrowseType.ARTIST -> {
                    val page = MusicRepository.artist(browseId)
                    if (page.songs.isNotEmpty()) return page.songs.take(maxSongs)
                }
                BrowseType.ALBUM, BrowseType.PLAYLIST -> {
                    val collection = MusicRepository.collection(browseId)
                    if (collection.songs.isNotEmpty()) return collection.songs.take(maxSongs)
                }
                BrowseType.OTHER -> Unit
            }
        }

        val songs = allResults.mapNotNull { (it as? SearchResult.TopTrack)?.song ?: (it as? SearchResult.Track)?.song }
        if (songs.isNotEmpty()) return songs.take(maxSongs)

        return emptyList()
    }
}
