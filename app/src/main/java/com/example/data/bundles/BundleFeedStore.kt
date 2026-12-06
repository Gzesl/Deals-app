package com.example.data.bundles

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Process-wide, file-backed store of discovered bundles shared by the Bundles tab and the
 * background hunter, so bundles found in the background show instantly when the tab opens.
 */
class BundleFeedStore private constructor(private val file: File) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val mutex = Mutex()
    private val _feed = MutableStateFlow(load())
    val feed: StateFlow<BundleFeedSnapshot> = _feed.asStateFlow()

    /** True while any hunt (background or manual) is running in this process. */
    private val _isHunting = MutableStateFlow(false)
    val isHunting: StateFlow<Boolean> = _isHunting.asStateFlow()

    fun tryStartHunt(): Boolean = _isHunting.compareAndSet(expect = false, update = true)

    fun finishHunt() {
        _isHunting.value = false
    }

    suspend fun update(transform: (BundleFeedSnapshot) -> BundleFeedSnapshot): BundleFeedSnapshot =
        mutex.withLock {
            val next = transform(_feed.value)
            _feed.value = next
            withContext(Dispatchers.IO) {
                runCatching {
                    val tmp = File(file.parentFile, file.name + ".tmp")
                    tmp.writeText(json.encodeToString(BundleFeedSnapshot.serializer(), next))
                    if (!tmp.renameTo(file)) {
                        file.writeText(tmp.readText())
                        tmp.delete()
                    }
                }
            }
            next
        }

    private fun load(): BundleFeedSnapshot = runCatching {
        if (file.exists()) json.decodeFromString(BundleFeedSnapshot.serializer(), file.readText()) else BundleFeedSnapshot()
    }.getOrDefault(BundleFeedSnapshot())

    companion object {
        @Volatile
        private var instance: BundleFeedStore? = null

        fun get(context: Context): BundleFeedStore =
            instance ?: synchronized(this) {
                instance ?: BundleFeedStore(File(context.applicationContext.filesDir, "bundle_feed_v2.json")).also {
                    instance = it
                }
            }
    }
}
