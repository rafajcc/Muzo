package com.opentune.data.config

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RemoteSection(val id: String, val enabled: Boolean = true, val title: String = "")
data class RemoteBanner(val id: String, val title: String, val body: String, val action: String, val url: String, val platforms: Set<String>)
data class RemotePlaylist(val id: String, val title: String, val browseId: String, val artwork: String?)
data class RemoteSource(val id: String, val name: String, val url: String, val enabled: Boolean)

data class AppConfig(
    val revision: Long = 0,
    val expiresAt: Long = Long.MAX_VALUE,
    val sections: List<RemoteSection> = RemoteConfigProtocol.sectionIds.map { RemoteSection(it) },
    val banners: List<RemoteBanner> = emptyList(),
    val playlists: List<RemotePlaylist> = emptyList(),
    val sources: List<RemoteSource>? = null,
    val github: String = "https://github.com/justshivv/Opentune",
    val discord: String = "https://discord.gg/6udrCVh5n",
    val web: String = "https://justshivv.github.io/Opentune/player/",
    val tv: String = "https://justshivv.github.io/Opentune/",
    val timeoutMs: Long = 8000,
    val retries: Int = 2,
    val communityPrompts: Boolean = true,
) {
    fun title(id: String, fallback: String) = sections.firstOrNull { it.id == id }?.title?.ifBlank { fallback } ?: fallback
}

object RemoteConfigProtocol {
    val sectionIds = listOf("speed-dial", "quick-picks", "mixes", "spotify-mixes", "featured-playlists", "recommendations")
}

/** Local configuration container (independent of external servers). */
object RemoteConfig {
    private val mutable = MutableStateFlow(AppConfig())
    val state = mutable.asStateFlow()
    val current: AppConfig get() = mutable.value
    private val mutex = Mutex()

    fun init(context: Context) {
        mutable.value = AppConfig()
    }

    suspend fun refresh(force: Boolean = false): Boolean = mutex.withLock {
        mutable.value = AppConfig()
        true
    }
}
