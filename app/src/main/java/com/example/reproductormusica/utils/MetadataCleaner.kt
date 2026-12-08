package com.example.reproductormusica.utils

import android.net.Uri
import java.text.Normalizer

object MetadataCleaner {
    private val promotionalSuffix = Regex(
        """\s*(?:[-|•]\s*)?(?:\(|\[)?\s*(?:official\s+)?(?:music\s+)?(?:video|audio|lyrics?|visuali[sz]er|performance|live\s+session)(?:\s*\([^)]*\)|\s*\[[^]]*])?\s*(?:\)|\])?\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val technicalSuffix = Regex(
        "\\s*[\\[(]\\s*(?:4k|8k|hd|hq|1080p|720p|official|lyrics?|audio|video|remaster(?:ed)?(?:\\s+\\d{4})?)\\s*[\\]) ]\\s*$",
        RegexOption.IGNORE_CASE
    )
    private val trackPrefix = Regex("""^\s*\d{1,3}\s*[._-]\s*""")
    private val repeatedWhitespace = Regex("""\s+""")
    private val artistCreditSeparator = Regex(
        """\s*(?:,|&|\bfeat(?:uring)?\.?|\bft\.?)\s*""",
        RegexOption.IGNORE_CASE
    )

    fun cleanTrackTitle(raw: String): String {
        var value = cleanSeparators(removeFileExtension(raw))
        value = trackPrefix.replace(value, "")
        repeat(3) {
            value = promotionalSuffix.replace(value, "").trim()
            value = technicalSuffix.replace(value, "").trim()
        }
        return repeatedWhitespace.replace(value.trim(' ', '-', '–', '—', '_', '.', '|', '•'), " ").trim()
    }

    fun cleanArtistName(raw: String): String {
        var value = raw.trim()
        value = value.replace(Regex("""\s*[-|]\s*(?:topic|vevo)\s*$""", RegexOption.IGNORE_CASE), "")
        value = value.replace(Regex("""\s+vevo\s*$""", RegexOption.IGNORE_CASE), "")
        value = value.replace(Regex("""\s+(?:official\s+)?topic\s*$""", RegexOption.IGNORE_CASE), "")
        value = value.replace('_', ' ')
        return repeatedWhitespace.replace(value, " ").trim(' ', '-', '–', '—', '|')
    }

    fun splitArtistCredits(raw: String): List<String> = artistCreditSeparator
        .split(cleanArtistName(raw))
        .map(::cleanArtistName)
        .filter(String::isNotBlank)
        .distinctBy { it.lowercase() }

    fun cleanAlbumName(raw: String): String =
        repeatedWhitespace.replace(raw.replace('_', ' '), " ").trim()

    fun cleanFileName(raw: String): String {
        val normalizedPath = raw.replace(92.toChar(), '/')
        val lastSegment = Uri.parse(normalizedPath).lastPathSegment
            ?.let(Uri::decode)
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: normalizedPath.substringAfterLast('/')
        return cleanTrackTitle(lastSegment)
    }

    fun normalizedForMatch(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{Mn}+"), "")
            .replace("&", " and ")
            .replace(Regex("""\b(?:feat(?:uring)?|ft)\.?\s+.*$"""), "")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
            .replace(repeatedWhitespace, " ")
    }

    private fun removeFileExtension(raw: String): String =
        raw.trim().replace(
            Regex("""\.(?:mp3|m4a|aac|flac|wav|ogg|opus|wma|mp4|webm)$""", RegexOption.IGNORE_CASE),
            ""
        )

    private fun cleanSeparators(raw: String): String =
        raw.replace('_', ' ')
            .replace(Regex("""\s*[-–—|•]\s*"""), " - ")
            .replace(repeatedWhitespace, " ")
            .trim()
}
