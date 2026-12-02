package com.weldstock.inventory.util

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.weldstock.inventory.network.WeldApiClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ProductImageCache(
    private val apiClient: WeldApiClient,
    private val maxEntries: Int = 80
) {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean {
            return size > maxEntries
        }
    }
    private val failedKeys = HashSet<String>()
    private val mutex = Mutex()

    suspend fun getOrFetch(productId: String, updatedAtMs: Long): ImageBitmap? {
        val cacheKey = "${productId}_$updatedAtMs"
        mutex.withLock {
            cache[cacheKey]?.let { return it }
            if (failedKeys.contains(cacheKey)) return null
        }

        val bytes = apiClient.fetchProductImageBytes(productId)
        if (bytes == null || bytes.isEmpty()) {
            mutex.withLock { failedKeys.add(cacheKey) }
            return null
        }

        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }

        mutex.withLock {
            if (decoded != null) {
                cache[cacheKey] = decoded
            } else {
                failedKeys.add(cacheKey)
            }
        }
        return decoded
    }

    suspend fun putPreviewBytes(productId: String, updatedAtMs: Long, bytes: ByteArray) {
        val decoded = try {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        } ?: return

        val cacheKey = "${productId}_$updatedAtMs"
        mutex.withLock {
            failedKeys.remove(cacheKey)
            cache[cacheKey] = decoded
        }
    }

    suspend fun evict(productId: String) {
        val prefix = "${productId}_"
        mutex.withLock {
            cache.keys.removeAll { it.startsWith(prefix) }
            failedKeys.removeAll { it.startsWith(prefix) }
        }
    }

    suspend fun clear() {
        mutex.withLock {
            cache.clear()
            failedKeys.clear()
        }
    }
}
