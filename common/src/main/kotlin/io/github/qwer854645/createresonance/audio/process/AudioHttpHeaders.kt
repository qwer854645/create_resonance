package io.github.qwer854645.createresonance.audio.process

internal fun formatAudioHttpHeaders(headers: Map<String, String>): String {
    val normalized = headers.entries.map { (key, value) -> key.trim() to value.trim() }.toMutableList()
    if (normalized.none { it.first.equals("User-Agent", ignoreCase = true) }) {
        normalized.add("User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
    }
    return normalized.joinToString(separator = "\r\n", postfix = "\r\n") { (key, value) -> "$key: $value" }
}
