package com.opentune.data.addons

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Public owner-curated catalog (local container).
 */
object CommunityAddons {
    private val mutex = Mutex()
    private var lastCheck = 0L
    private const val EVERY_MS = 10 * 60_000L

    suspend fun refresh(force: Boolean = false): Boolean = mutex.withLock {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && now - lastCheck < EVERY_MS && lastCheck != 0L) return@withLock true
        withContext(Dispatchers.IO) {
            try {
                com.opentune.data.config.RemoteConfig.refresh(force)
                val managed = com.opentune.data.config.RemoteConfig.current.sources.orEmpty()
                val incoming = mutableListOf<AudioAddon>()
                for (item in managed) {
                    val id = item.id; require(id.matches(Regex("[A-Za-z0-9_-]{1,64}")))
                    val name = item.name.take(80)
                    val url = AddonProtocol.normalize(item.url)
                    val off = !item.enabled
                    val existing = AddonStore.addons.value.firstOrNull { it.key == "admin:$id" && it.base == url }
                    val manifest = existing?.manifest ?: AddonManifest("admin:$id", name, "")
                    incoming += AudioAddon("admin:$id", url, manifest.copy(name = name), admin = true, ownerOff = off)
                }
                AddonStore.syncCommunity(incoming)
                lastCheck = now
                true
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { true }
        }
    }
}
