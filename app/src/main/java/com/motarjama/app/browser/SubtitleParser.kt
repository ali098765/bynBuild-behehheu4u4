package com.motarjama.app.browser

import org.json.JSONArray

data class SubtitleCue(
    val startMs: Long,
    val endMs: Long,
    val text: String
)

object SubtitleParser {
    private val TIMESTAMP_REGEX = Regex(
        """(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})\s*-->\s*(\d{1,2}:)?(\d{2}):(\d{2})[.,](\d{3})"""
    )

    /** Parses WebVTT (.vtt) or SubRip (.srt) text into timestamped [SubtitleCue] items. */
    fun parseVttOrSrt(raw: String): List<SubtitleCue> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val cues = ArrayList<SubtitleCue>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i].trim()
            val match = TIMESTAMP_REGEX.find(line)
            if (match != null) {
                val startMs = parseTimestampMs(
                    match.groupValues[1],
                    match.groupValues[2],
                    match.groupValues[3],
                    match.groupValues[4]
                )
                val endMs = parseTimestampMs(
                    match.groupValues[5],
                    match.groupValues[6],
                    match.groupValues[7],
                    match.groupValues[8]
                )
                i++
                val textBuilder = StringBuilder()
                while (i < lines.size && lines[i].trim().isNotEmpty()) {
                    val cleaned = lines[i]
                        .replace(Regex("<[^>]+>"), "")
                        .trim()
                    if (cleaned.isNotEmpty()) {
                        if (textBuilder.isNotEmpty()) textBuilder.append(' ')
                        textBuilder.append(cleaned)
                    }
                    i++
                }
                val text = textBuilder.toString().trim()
                if (text.isNotEmpty() && endMs > startMs) {
                    cues.add(SubtitleCue(startMs, endMs, text))
                }
            } else {
                i++
            }
        }
        return cues.sortedBy { it.startMs }
    }

    /** Parses Gemini JSON array response `[{"start": 1.2, "end": 4.0, "text": "..."}]` offset by [baseOffsetMs]. */
    fun parseGeminiTimedJson(rawResponse: String, baseOffsetMs: Long): List<SubtitleCue> {
        val startIdx = rawResponse.indexOf('[')
        val endIdx = rawResponse.lastIndexOf(']')
        if (startIdx == -1 || endIdx <= startIdx) return emptyList()

        val jsonSlice = rawResponse.substring(startIdx, endIdx + 1)
        val array = try {
            JSONArray(jsonSlice)
        } catch (_: Exception) {
            return emptyList()
        }

        val cues = ArrayList<SubtitleCue>(array.length())
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val startSec = obj.optDouble("start", -1.0)
            val endSec = obj.optDouble("end", -1.0)
            val text = obj.optString("text", "").trim()
            if (startSec >= 0.0 && endSec > startSec && text.isNotEmpty()) {
                cues.add(
                    SubtitleCue(
                        startMs = baseOffsetMs + (startSec * 1000.0).toLong(),
                        endMs = baseOffsetMs + (endSec * 1000.0).toLong(),
                        text = text
                    )
                )
            }
        }
        return cues.sortedBy { it.startMs }
    }

    private fun parseTimestampMs(
        hoursPart: String,
        minutesPart: String,
        secondsPart: String,
        millisPart: String
    ): Long {
        val hours = hoursPart.trimEnd(':').toLongOrNull() ?: 0L
        val minutes = minutesPart.toLongOrNull() ?: 0L
        val seconds = secondsPart.toLongOrNull() ?: 0L
        val millis = millisPart.toLongOrNull() ?: 0L
        return (hours * 3600_000L) + (minutes * 60_000L) + (seconds * 1000L) + millis
    }
}
