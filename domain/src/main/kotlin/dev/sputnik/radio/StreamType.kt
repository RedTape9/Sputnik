package dev.sputnik.radio

/**
 * The media type a receiver such as a TV needs to be told before it plays a stream.
 * The codec the directory names decides; without one, MP3 is by far the most common guess.
 */
fun Stream.mediaType(): String = when {
    // The directory does not mark every HLS stream; the address gives the rest away.
    hls || url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true) -> "application/x-mpegURL"
    codec.uppercase().startsWith("AAC") -> "audio/aac"
    codec.uppercase() in setOf("OGG", "VORBIS") -> "audio/ogg"
    codec.uppercase() == "OPUS" -> "audio/ogg"
    codec.uppercase() == "FLAC" -> "audio/flac"
    else -> "audio/mpeg"
}
