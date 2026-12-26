package io.github.qwer854645.createresonance.audio.info

import kotlinx.coroutines.CancellationException
import io.github.qwer854645.createresonance.audio.process.FFprobeExecutor
import io.github.qwer854645.createresonance.audio.process.YTdlpExecutor
import io.github.qwer854645.createresonance.config.ClientConfig
import io.github.qwer854645.createresonance.foundation.debug
import java.net.URI
import java.time.Instant
import kotlin.time.Duration.Companion.minutes

/**
 * FFMPEG ready audio data
 */
data class AudioInfo(
    val audioUrl: String,
    val durationSeconds: Int,
    val title: String,
    val sampleRate: Float,
    val isLive: Boolean,
    val httpHeaders: Map<String, String> = emptyMap(),
    val timestamp: Long = System.currentTimeMillis(), // Default to creation time
) {
    companion object {
        suspend fun resolveUrl(rawUrl: String): AudioInfo =
            try {
                AudioInfoCache.getAudioInfo(rawUrl, AudioInfoCache.InfoExtractionStrategy.Companion.FFProbeStrat)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (ClientConfig.debugAudioPlayer.get()) {
                    "[AUDIO PLAYER MAYBE FAIL] Url extraction with FFProbe failed, please check why\n cause:${e.message ?: "no explicit cause.. wtf"}"
                        .debug()
                }
                AudioInfoCache.getAudioInfo(rawUrl, AudioInfoCache.InfoExtractionStrategy.Companion.YtdlpStrat)
            }
    }
}

/**
 * [AudioInfo] Cache
 */
object AudioInfoCache {
    private val cache = ExpiringCache<String, AudioInfo>(256, 15.minutes.inWholeMilliseconds)
    private val cacheLock = Any()
    private var generation = 0L
    private data class RequestKey(val url: String, val strategy: InfoExtractionStrategy, val generation: Long)
    private val requests = SharedRequests<RequestKey, AudioInfo>()
    private val ytdlpWrapper: YTdlpExecutor by lazy { YTdlpExecutor() }
    private val ffprobeWrapper: FFprobeExecutor by lazy { FFprobeExecutor() }

    interface InfoExtractionStrategy {
        suspend fun extract(rawUrl: String): AudioInfo

        companion object {
            object YtdlpStrat : InfoExtractionStrategy {
                override suspend fun extract(rawUrl: String): AudioInfo = ytdlpWrapper.extractAudioInfo(rawUrl)
            }

            object FFProbeStrat : InfoExtractionStrategy {
                override suspend fun extract(rawUrl: String): AudioInfo = ffprobeWrapper.probe(rawUrl)
            }
        }
    }

    suspend fun getAudioInfo(
        url: String,
        strategy: InfoExtractionStrategy,
    ): AudioInfo {
        val requestGeneration = synchronized(cacheLock) { generation }
        cache[url]?.let { entry ->
            if (!isUrlStillValid(entry.audioUrl)) {
                cache.remove(url)
                return@let
            }

            return entry
        }

        return requests.get(RequestKey(url, strategy, requestGeneration)) {
            // Another request may have populated the cache before this task starts.
            synchronized(cacheLock) {
                if (generation != requestGeneration) throw CancellationException("Audio session ended")
                cache[url]?.takeIf { isUrlStillValid(it.audioUrl) }
            } ?: strategy.extract(url).also {
                synchronized(cacheLock) {
                    if (generation == requestGeneration) cache[url] = it
                }
            }
        }
    }

    private fun isUrlStillValid(audioUrl: String): Boolean {
        return try {
            val expire =
                URI
                    .create(audioUrl)
                    .query ?: return true
            val expiry = expire
                    .split("&")
                    .firstOrNull { it.startsWith("expire=") }
                    ?.substringAfter("expire=")
                    ?.toLong()
                    ?: return true
            Instant.ofEpochSecond(expiry).isAfter(Instant.now())
        } catch (e: Exception) {
            true
        }
    }

    fun clear() = synchronized(cacheLock) {
        generation++
        cache.clear()
        requests.clear()
    }

    fun size(): Int = cache.size()
}
