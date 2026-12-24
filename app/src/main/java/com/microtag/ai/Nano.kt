package com.microtag.ai

import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/**
 * Gemini Nano, the small model that Android's AICore keeps on some phones. It needs no key and nothing leaves the
 * phone. Its window is short (under 4,000 tokens) and it answers only while the app is open, so it suits writing a rule
 * and is a poor fit for shortening chips in the background.
 */
object Nano {
    enum class State { READY, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }

    /** The most of a request that is sent, in characters: about 2,500 tokens, leaving room for the answer. */
    private const val MAX_CHARS = 9_000

    private val model by lazy { Generation.getClient() }

    suspend fun state(): State = try {
        when (model.checkStatus()) {
            FeatureStatus.AVAILABLE -> State.READY
            FeatureStatus.DOWNLOADABLE -> State.DOWNLOADABLE
            FeatureStatus.DOWNLOADING -> State.DOWNLOADING
            else -> State.UNAVAILABLE
        }
    } catch (_: Exception) {
        State.UNAVAILABLE
    }

    /** Fetches the model. True when it finished. [onBytes] gets the total so far. */
    suspend fun download(onBytes: (Long) -> Unit = {}): Boolean {
        var ok = false
        try {
            model.download().collect { s ->
                when (s) {
                    is DownloadStatus.DownloadProgress -> onBytes(s.totalBytesDownloaded)
                    DownloadStatus.DownloadCompleted -> ok = true
                    is DownloadStatus.DownloadFailed -> ok = false
                    else -> {}
                }
            }
        } catch (_: Exception) {
            ok = false
        }
        return ok
    }

    /** One round trip, like the cloud providers. Blocking: call it off the main thread. */
    val completer = Completer { system, user, maxTokens ->
        try {
            val prompt = (system + "\n\n" + user).let { if (it.length <= MAX_CHARS) it else system + "\n\n" + user.take(MAX_CHARS - system.length - 2) }
            val text = runBlocking(Dispatchers.IO) {
                withTimeout(30_000L) {
                    model.generateContent(
                        generateContentRequest(TextPart(prompt)) {
                            temperature = 0f
                            maxOutputTokens = maxTokens.coerceIn(16, 256)
                        }
                    ).candidates.firstOrNull()?.text
                }
            }
            if (text.isNullOrBlank()) AiResult(null, "Gemini Nano did not answer") else AiResult(text, null)
        } catch (e: Exception) {
            val why = e.message.orEmpty()
            AiResult(
                null,
                when {
                    why.contains("BACKGROUND", ignoreCase = true) -> "Gemini Nano only answers while TAG is open"
                    why.contains("QUOTA", ignoreCase = true) -> "Gemini Nano is busy, try again in a moment"
                    else -> "Gemini Nano is not ready on this phone"
                }
            )
        }
    }
}
