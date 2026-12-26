package io.github.qwer854645.createresonance.audio.bin

import java.io.File

object FFMPEGProvider : BinProvider("ffmpeg") {
    @Volatile
    private var cachedFfprobePath: String? = null
    private var ffprobeChecked = false

    val ffprobePath: String?
        get() {
            if (ffprobeChecked) {
                cachedFfprobePath?.let { cached ->
                    if (File(cached).exists()) return cached
                }
            }
            ffprobeChecked = true
            cachedFfprobePath = findBinary("ffprobe")?.absolutePath
            return cachedFfprobePath
        }

    fun isProbeAvailable(): Boolean {
        val execPath = ffprobePath
        return execPath != null && File(execPath).let { it.exists() && it.canExecute() }
    }

    override fun clearCache() {
        super.clearCache()
        cachedFfprobePath = null
        ffprobeChecked = false
    }

    override fun getDownloadUrl(): String =
        when {
            isWindows -> {
                releaseUrl(variant = "win64-lgpl", extension = "zip")
            }

            isMac -> {
                if (isMacSilicon) {
                    throw LibraryDownloadUrlUnavailable(
                        "No static FFmpeg builds available for Apple Silicon. " +
                            "Please install ffmpeg manually (e.g. via Homebrew: brew install ffmpeg) " +
                            "and place it in ${directory.absolutePath}",
                    )
                }
                "https://evermeet.cx/ffmpeg/getrelease/ffmpeg/zip"
            }

            isLinux -> {
                releaseUrl(
                    variant = if (isArm) "linuxarm64-lgpl" else "linux64-lgpl",
                    extension = "tar.xz",
                )
            }

            else -> {
                throw UnsupportedOperationException("Unsupported OS: ${System.getProperty("os.name")}")
            }
        }

    private fun releaseUrl(
        variant: String,
        extension: String,
    ): String =
        "https://github.com/FFmpeg-Builds/FFmpeg-Builds/releases/download/latest/ffmpeg-master-latest-$variant.$extension"
}
