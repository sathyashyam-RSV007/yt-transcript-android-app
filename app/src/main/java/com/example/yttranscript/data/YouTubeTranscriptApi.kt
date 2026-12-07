package com.example.yttranscript.data

import org.json.JSONArray
import org.json.JSONObject
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

// --- Data Models ---

data class FetchedTranscriptSnippet(
    val text: String,
    val start: Double,
    val duration: Double
)

data class FetchedTranscript(
    val snippets: List<FetchedTranscriptSnippet>,
    val videoId: String,
    val language: String,
    val languageCode: String,
    val isGenerated: Boolean
) : Iterable<FetchedTranscriptSnippet> {

    override fun iterator(): Iterator<FetchedTranscriptSnippet> = snippets.iterator()

    fun toPlainText(separator: String = " "): String =
        snippets.joinToString(separator) { it.text.replace("\n", " ").trim() }

    fun toTimestampedText(): String = snippets.joinToString("\n") { snippet ->
        "[${formatTimestamp(snippet.start)}] ${snippet.text.replace("\n", " ").trim()}"
    }
}

/** Formats seconds as mm:ss, or h:mm:ss once the video passes one hour. Locale-independent. */
internal fun formatTimestamp(startSeconds: Double): String {
    val total = startSeconds.toInt().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
    }
}

data class TranslationLanguage(
    val language: String,
    val languageCode: String
)

// --- Typed Exceptions (mirrors _errors.py) ---

sealed class YouTubeTranscriptException(message: String, cause: Throwable? = null) :
    Exception(message, cause)

class InvalidVideoId(input: String) :
    YouTubeTranscriptException("Could not extract a valid YouTube video ID from: $input")

class VideoUnavailable(videoId: String) :
    YouTubeTranscriptException("Video '$videoId' is unavailable.")

class VideoUnplayable(videoId: String, reason: String) :
    YouTubeTranscriptException("Video '$videoId' is unplayable: $reason")

class AgeRestricted(videoId: String) :
    YouTubeTranscriptException("Video '$videoId' is age-restricted and requires authentication.")

class IpBlocked(videoId: String) :
    YouTubeTranscriptException("YouTube blocked requests from this IP (CAPTCHA or HTTP 429) for '$videoId'.")

class RequestBlocked(videoId: String, reason: String) :
    YouTubeTranscriptException("Request blocked for '$videoId': $reason")

class TranscriptsDisabled(videoId: String) :
    YouTubeTranscriptException("Transcripts are disabled for video '$videoId'.")

class NoTranscriptFound(videoId: String, requestedLanguages: List<String>) :
    YouTubeTranscriptException("No transcript found for '$videoId' in languages: $requestedLanguages")

class NotTranslatable(languageCode: String) :
    YouTubeTranscriptException("Transcript '$languageCode' cannot be translated.")

class TranslationLanguageNotAvailable(languageCode: String) :
    YouTubeTranscriptException("Translation language '$languageCode' is not available.")

class FailedToCreateConsentCookie(videoId: String) :
    YouTubeTranscriptException("Failed to bypass YouTube consent gate for '$videoId'.")

class PoTokenRequired(videoId: String) :
    YouTubeTranscriptException("Video '$videoId' requires a YouTube PO token to fetch captions.")

class YouTubeDataUnparsable(videoId: String, details: String = "") :
    YouTubeTranscriptException("Could not parse YouTube response for '$videoId'. $details".trim())

class YouTubeRequestFailed(videoId: String, statusCode: Int, details: String = "") :
    YouTubeTranscriptException("YouTube HTTP request failed ($statusCode) for '$videoId'. $details".trim())

// --- Transcript & TranscriptList ---

class Transcript internal constructor(
    private val httpClient: SimpleHttpClient,
    val videoId: String,
    private val url: String,
    val language: String,
    val languageCode: String,
    val isGenerated: Boolean,
    val translationLanguages: List<TranslationLanguage>
) {
    private val translationMap: Map<String, String> =
        translationLanguages.associate { it.languageCode to it.language }

    val isTranslatable: Boolean
        get() = translationLanguages.isNotEmpty()

    fun fetch(preserveFormatting: Boolean = false): FetchedTranscript {
        if (url.contains("&exp=xpe")) {
            throw PoTokenRequired(videoId)
        }

        val response = httpClient.get(url, videoId)
        if (response.isBlank()) {
            throw YouTubeDataUnparsable(videoId, "Empty XML transcript response.")
        }

        val snippets = TranscriptXmlParser.parse(response, videoId, preserveFormatting)
        return FetchedTranscript(
            snippets = snippets,
            videoId = videoId,
            language = language,
            languageCode = languageCode,
            isGenerated = isGenerated
        )
    }

    fun translate(languageCode: String): Transcript {
        if (!isTranslatable) {
            throw NotTranslatable(this.languageCode)
        }
        val targetLanguageName = translationMap[languageCode]
            ?: throw TranslationLanguageNotAvailable(languageCode)

        return Transcript(
            httpClient = httpClient,
            videoId = videoId,
            url = "$url&tlang=$languageCode",
            language = targetLanguageName,
            languageCode = languageCode,
            isGenerated = true,
            translationLanguages = emptyList()
        )
    }
}

class TranscriptList internal constructor(
    val videoId: String,
    private val manuallyCreatedTranscripts: Map<String, Transcript>,
    private val generatedTranscripts: Map<String, Transcript>,
    val translationLanguages: List<TranslationLanguage>
) : Iterable<Transcript> {

    override fun iterator(): Iterator<Transcript> =
        (manuallyCreatedTranscripts.values + generatedTranscripts.values).iterator()

    fun findTranscript(languageCodes: List<String>): Transcript =
        findIn(languageCodes, listOf(manuallyCreatedTranscripts, generatedTranscripts))

    fun findManuallyCreatedTranscript(languageCodes: List<String>): Transcript =
        findIn(languageCodes, listOf(manuallyCreatedTranscripts))

    fun findGeneratedTranscript(languageCodes: List<String>): Transcript =
        findIn(languageCodes, listOf(generatedTranscripts))

    fun firstAvailableOrNull(): Transcript? =
        manuallyCreatedTranscripts.values.firstOrNull()
            ?: generatedTranscripts.values.firstOrNull()

    private fun findIn(
        languageCodes: List<String>,
        sources: List<Map<String, Transcript>>
    ): Transcript {
        for (code in languageCodes) {
            for (source in sources) {
                source[code]?.let { return it }
            }
        }
        throw NoTranscriptFound(videoId, languageCodes)
    }
}

// --- Main Entry Point ---

class YouTubeTranscriptApi(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 15_000
) {
    private val httpClient = SimpleHttpClient(connectTimeoutMs, readTimeoutMs)

    /**
     * Fetches a transcript for a YouTube video ID or full URL.
     * Prefer calling this inside Dispatchers.IO on Android.
     */
    fun fetch(
        videoIdOrUrl: String,
        languages: List<String> = listOf("en"),
        preserveFormatting: Boolean = false
    ): FetchedTranscript {
        val transcriptList = list(videoIdOrUrl)
        return transcriptList.findTranscript(languages).fetch(preserveFormatting)
    }

    /**
     * Lists all manually created and auto-generated transcripts for a video.
     */
    fun list(videoIdOrUrl: String): TranscriptList {
        val videoId = extractVideoId(videoIdOrUrl)
        val html = fetchVideoHtml(videoId)
        val apiKey = extractInnertubeApiKey(html, videoId)
        val innertubeData = fetchInnertubeData(videoId, apiKey)
        val captionsJson = extractCaptionsJson(innertubeData, videoId)
        return buildTranscriptList(videoId, captionsJson)
    }

    private fun fetchVideoHtml(videoId: String): String {
        val watchUrl = WATCH_URL_TEMPLATE.format(videoId)
        var html = httpClient.get(watchUrl, videoId)

        if (html.contains("""action="https://consent.youtube.com/s"""")) {
            val consentValue = CONSENT_VALUE_REGEX.find(html)?.groupValues?.getOrNull(1)
                ?: throw FailedToCreateConsentCookie(videoId)

            httpClient.consentCookie = "CONSENT=YES+$consentValue"
            html = httpClient.get(watchUrl, videoId)

            if (html.contains("""action="https://consent.youtube.com/s"""")) {
                throw FailedToCreateConsentCookie(videoId)
            }
        }
        return html
    }

    private fun extractInnertubeApiKey(html: String, videoId: String): String {
        val match = INNERTUBE_API_KEY_REGEX.find(html)
        if (match != null) {
            return match.groupValues[1]
        }
        if (html.contains("""class="g-recaptcha"""")) {
            throw IpBlocked(videoId)
        }
        throw YouTubeDataUnparsable(videoId, "INNERTUBE_API_KEY not found in watch page.")
    }

    private fun fetchInnertubeData(videoId: String, apiKey: String): JSONObject {
        val url = INNERTUBE_API_URL_TEMPLATE.format(apiKey)
        val payload = JSONObject().apply {
            put("videoId", videoId)
            put("context", JSONObject().apply {
                put("client", JSONObject().apply {
                    put("clientName", INNERTUBE_CLIENT_NAME)
                    put("clientVersion", INNERTUBE_CLIENT_VERSION)
                })
            })
        }

        val responseText = httpClient.postJson(url, payload.toString(), videoId)
        return try {
            JSONObject(responseText)
        } catch (e: Exception) {
            throw YouTubeDataUnparsable(videoId, "Invalid JSON from InnerTube player endpoint.")
        }
    }

    private fun extractCaptionsJson(innertubeData: JSONObject, videoId: String): JSONObject {
        assertPlayability(innertubeData.optJSONObject("playabilityStatus"), videoId)

        val captions = innertubeData
            .optJSONObject("captions")
            ?.optJSONObject("playerCaptionsTracklistRenderer")

        if (captions == null || !captions.has("captionTracks")) {
            throw TranscriptsDisabled(videoId)
        }
        return captions
    }

    private fun assertPlayability(playability: JSONObject?, videoId: String) {
        if (playability == null) return
        val status = playability.optString("status")
        if (status == "OK" || status.isEmpty()) return

        val reason = playability.optString("reason")
        when (status) {
            "LOGIN_REQUIRED" -> when {
                reason.contains("Sign in to confirm you're not a bot", ignoreCase = true) ->
                    throw RequestBlocked(videoId, reason)
                reason.contains("inappropriate for some users", ignoreCase = true) ->
                    throw AgeRestricted(videoId)
                else -> throw VideoUnplayable(videoId, reason.ifBlank { status })
            }
            "ERROR" -> {
                if (reason.contains("Video unavailable", ignoreCase = true)) {
                    throw VideoUnavailable(videoId)
                }
                throw VideoUnplayable(videoId, reason.ifBlank { status })
            }
            else -> throw VideoUnplayable(videoId, reason.ifBlank { status })
        }
    }

    private fun buildTranscriptList(videoId: String, captionsJson: JSONObject): TranscriptList {
        val translationLanguages = mutableListOf<TranslationLanguage>()
        val rawTranslations: JSONArray? = captionsJson.optJSONArray("translationLanguages")
        if (rawTranslations != null) {
            for (i in 0 until rawTranslations.length()) {
                val item = rawTranslations.optJSONObject(i) ?: continue
                val langName = parseNameField(item.optJSONObject("languageName"))
                val langCode = item.optString("languageCode")
                if (langName.isNotEmpty() && langCode.isNotEmpty()) {
                    translationLanguages += TranslationLanguage(langName, langCode)
                }
            }
        }

        val manual = linkedMapOf<String, Transcript>()
        val generated = linkedMapOf<String, Transcript>()
        val tracks = captionsJson.optJSONArray("captionTracks") ?: JSONArray()

        for (i in 0 until tracks.length()) {
            val track = tracks.optJSONObject(i) ?: continue
            val isAsr = track.optString("kind") == "asr"
            val languageCode = track.optString("languageCode")
            val languageName = parseNameField(track.optJSONObject("name")).ifEmpty { languageCode }
            val rawBaseUrl = track.optString("baseUrl")
            if (rawBaseUrl.isEmpty() || languageCode.isEmpty()) continue

            val cleanUrl = rawBaseUrl.replace("&fmt=srv3", "")
            val translatable = track.optBoolean("isTranslatable", false)

            val transcript = Transcript(
                httpClient = httpClient,
                videoId = videoId,
                url = cleanUrl,
                language = languageName,
                languageCode = languageCode,
                isGenerated = isAsr,
                translationLanguages = if (translatable) translationLanguages else emptyList()
            )

            if (isAsr) {
                generated[languageCode] = transcript
            } else {
                manual[languageCode] = transcript
            }
        }

        return TranscriptList(
            videoId = videoId,
            manuallyCreatedTranscripts = manual,
            generatedTranscripts = generated,
            translationLanguages = translationLanguages
        )
    }

    private fun parseNameField(nameObj: JSONObject?): String {
        if (nameObj == null) return ""
        val simple = nameObj.optString("simpleText")
        if (simple.isNotEmpty()) return simple
        val runs = nameObj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }
    }

    companion object {
        private const val WATCH_URL_TEMPLATE = "https://www.youtube.com/watch?v=%s"
        private const val INNERTUBE_API_URL_TEMPLATE =
            "https://www.youtube.com/youtubei/v1/player?key=%s"
        private const val INNERTUBE_CLIENT_NAME = "ANDROID"
        private const val INNERTUBE_CLIENT_VERSION = "20.10.38"

        private val VIDEO_ID_ONLY_REGEX = Regex("^[a-zA-Z0-9_-]{11}$")
        private val VIDEO_URL_REGEX =
            Regex("""(?:v=|youtu\.be/|shorts/|embed/|live/)([a-zA-Z0-9_-]{11})""")
        private val INNERTUBE_API_KEY_REGEX =
            Regex(""""INNERTUBE_API_KEY":\s*"([a-zA-Z0-9_-]+)"""")
        private val CONSENT_VALUE_REGEX =
            Regex("""name="v"\s+value="(.*?)"""")

        fun extractVideoId(input: String): String {
            val trimmed = input.trim()
            if (VIDEO_ID_ONLY_REGEX.matches(trimmed)) return trimmed
            return VIDEO_URL_REGEX.find(trimmed)?.groupValues?.getOrNull(1)
                ?: throw InvalidVideoId(input)
        }
    }
}

// --- Zero-Dependency HTTP Client ---

internal class SimpleHttpClient(
    private val connectTimeoutMs: Int,
    private val readTimeoutMs: Int
) {
    @Volatile
    var consentCookie: String? = null

    fun get(urlString: String, videoId: String): String {
        val conn = openConnection(urlString, "GET")
        return execute(conn, videoId)
    }

    fun postJson(urlString: String, jsonBody: String, videoId: String): String {
        val conn = openConnection(urlString, "POST").apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
        }
        conn.outputStream.use { out ->
            out.write(jsonBody.toByteArray(Charsets.UTF_8))
        }
        return execute(conn, videoId)
    }

    private fun openConnection(urlString: String, method: String): HttpURLConnection {
        return (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = connectTimeoutMs
            readTimeout = readTimeoutMs
            instanceFollowRedirects = true
            setRequestProperty("Accept-Language", "en-US")
            consentCookie?.let { setRequestProperty("Cookie", it) }
        }
    }

    private fun execute(conn: HttpURLConnection, videoId: String): String {
        return try {
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (statusCode == 429) {
                throw IpBlocked(videoId)
            }
            if (statusCode !in 200..299) {
                throw YouTubeRequestFailed(videoId, statusCode, body.take(200))
            }
            body
        } finally {
            conn.disconnect()
        }
    }
}

// --- XML Parser & HTML Entity Decoder ---

internal object TranscriptXmlParser {
    private val ALL_HTML_TAGS = Regex("<[^>]*>", RegexOption.IGNORE_CASE)
    private val NON_FORMATTING_TAGS = Regex(
        "</?(?!(?:strong|em|b|i|mark|small|del|ins|sub|sup)\\b)[^>]*>",
        RegexOption.IGNORE_CASE
    )
    private val ENTITY_REGEX = Regex("&(#[xX][0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos|nbsp);")

    fun parse(
        rawXml: String,
        videoId: String,
        preserveFormatting: Boolean
    ): List<FetchedTranscriptSnippet> {
        val document = try {
            val factory = DocumentBuilderFactory.newInstance().apply {
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            }
            factory.newDocumentBuilder().parse(InputSource(StringReader(rawXml)))
        } catch (e: Exception) {
            throw YouTubeDataUnparsable(videoId, "Malformed transcript XML: ${e.message}")
        }

        val tagRegex = if (preserveFormatting) NON_FORMATTING_TAGS else ALL_HTML_TAGS
        val nodes = document.getElementsByTagName("text")
        val snippets = ArrayList<FetchedTranscriptSnippet>(nodes.length)

        for (i in 0 until nodes.length) {
            val element = nodes.item(i) as? Element ?: continue
            val rawText = element.textContent ?: continue
            val cleanedText = tagRegex.replace(unescapeHtml(rawText), "")
            if (cleanedText.isBlank()) continue

            val start = element.getAttribute("start").toDoubleOrNull() ?: 0.0
            val duration = element.getAttribute("dur").toDoubleOrNull() ?: 0.0

            snippets += FetchedTranscriptSnippet(
                text = cleanedText,
                start = start,
                duration = duration
            )
        }
        return snippets
    }

    private fun unescapeHtml(input: String): String =
        ENTITY_REGEX.replace(input) { match ->
            when (val token = match.groupValues[1]) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val codePoint = if (token[1] == 'x' || token[1] == 'X') {
                        token.substring(2).toIntOrNull(16)
                    } else {
                        token.substring(1).toIntOrNull(10)
                    }
                    if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                        String(Character.toChars(codePoint))
                    } else {
                        match.value
                    }
                }
            }
        }
}