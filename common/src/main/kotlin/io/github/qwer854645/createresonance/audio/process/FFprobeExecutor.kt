package io.github.qwer854645.createresonance.audio.process

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.qwer854645.createresonance.audio.bin.FFMPEGProvider
import io.github.qwer854645.createresonance.audio.info.AudioInfo
import io.github.qwer854645.createresonance.foundation.err

/**
 * Runs ffprobe (bundled alongside ffmpeg) to extract container metadata from a URL
 * without downloading any audio data.
 *
 * Returns duration and title in a single fast probe call.
 */
class FFprobeExecutor {
    /**
     * Probes [url] and returns its duration (seconds) and title tag.
     * Returns null if ffprobe is unavailable or the probe fails.
     */
    suspend fun probe(url: String): AudioInfo =
        withContext(Dispatchers.IO) {
            try {
                val probePath =
                    FFMPEGProvider.ffprobePath
                        ?: throw IllegalStateException("FFprobeExecutor: ffprobe binary not found")

                val command =
                    listOf(
                        probePath,
                        "-v",
                        "quiet",
                        "-print_format",
                        "json",
                        "-show_entries",
                        "format=duration:format_tags=title",
                        "-user_agent",
                        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36",
                        url,
                    )

                val (output, _, exitCode) = ProbeProcessRunner.run(command, 30_000)

                    if (exitCode != 0 ||
                        output.isBlank()
                    ) {
                        throw IllegalStateException("FFprobeExecutor: Failed to probe, process exited with code $exitCode")
                    }

                    val json = Json { ignoreUnknownKeys = true }
                    val root = json.parseToJsonElement(output).jsonObject

                    if (root.isEmpty()) throw IllegalStateException("FFprobeExecutor: Failed to probe, output is empty")

                    val format = root["format"]?.jsonObject ?: throw IllegalStateException("FFprobeExecutor: Missing format data")
                    val streams = root["streams"]?.jsonArray

                    val durationRaw =
                        format["duration"]
                            ?.jsonPrimitive
                            ?.content
                            ?.toDoubleOrNull()

                    val duration = durationRaw?.toInt() ?: 0

                    val title =
                        format["tags"]
                            ?.jsonObject
                            ?.get("title")
                            ?.jsonPrimitive
                            ?.content
                            ?.takeIf { it.isNotBlank() }

                    val sampleRate =
                        streams
                            ?.firstOrNull()
                            ?.jsonObject
                            ?.get("sample_rate")
                            ?.jsonPrimitive
                            ?.content
                            ?.toFloatOrNull() ?: 48_000f

                    val icyTags = format["tags"]?.jsonObject
                    val hasIcyName = icyTags?.containsKey("icy-name") == true
                    val isLive = durationRaw == null || durationRaw == 0.0 || hasIcyName

                    AudioInfo(
                        audioUrl = url,
                        durationSeconds = duration,
                        title =
                            title ?: try {
                                val path = url.substringBefore('?').substringBefore('#')
                                val filename = path.substringAfterLast('/')
                                filename.ifBlank { "Unknown" }
                            } catch (_: Exception) {
                                "Unknown"
                            },
                        sampleRate = sampleRate,
                        isLive,
                    )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IllegalStateException("FFprobeExecutor: probe failed for $url: ${e.message}", e)
            }
        }
}
