package com.microtag.ai

import org.json.JSONObject
import java.net.URI

enum class AiProvider(val label: String) {
    /** Anthropic's Messages API. */
    ANTHROPIC("Anthropic"),
    /** Google's own Gemini API (generateContent), so any model name works, aliases such as "-latest" included. */
    GEMINI("Gemini"),
    /** Anything that speaks the chat-completions protocol: OpenAI, OpenRouter, a local Ollama. */
    OPENAI_COMPATIBLE("OpenAI-compatible"),
    /** Gemini Nano on the phone itself, through Android's AICore. No key, no network. */
    ON_DEVICE("Gemini Nano")
}

data class AiConfig(
    val provider: AiProvider = AiProvider.ANTHROPIC,
    val baseUrl: String = AiProtocol.defaultBase(AiProvider.ANTHROPIC),
    val model: String = AiProtocol.defaultModel(AiProvider.ANTHROPIC),
    /** The master switch. Off until the person turns it on and gives a key. */
    val enabled: Boolean = false,
    /** Shorten a long pill with the model. */
    val condense: Boolean = true,
    /** Help write rules with the model. */
    val ruleHelp: Boolean = true,
    val callsPerHour: Int = 30
)

class AiRequest(val url: String, val headers: Map<String, String>, val body: String)

class AiResult(val text: String?, val error: String?) {
    val ok: Boolean get() = text != null
}

/** One round trip. The real one talks to a provider; tests use a fake. */
fun interface Completer {
    fun complete(system: String, user: String, maxTokens: Int): AiResult
}

/** Requests and replies for each provider. Pure Kotlin, so it is tested on the JVM. */
object AiProtocol {
    fun defaultBase(p: AiProvider) = when (p) {
        AiProvider.ANTHROPIC -> "https://api.anthropic.com"
        AiProvider.GEMINI -> "https://generativelanguage.googleapis.com/v1beta"
        AiProvider.OPENAI_COMPATIBLE -> "https://api.openai.com/v1"
        AiProvider.ON_DEVICE -> ""
    }

    fun defaultModel(p: AiProvider) = when (p) {
        AiProvider.ANTHROPIC -> "claude-haiku-5-5"
        AiProvider.GEMINI -> "gemini-flash-latest"
        AiProvider.OPENAI_COMPATIBLE -> "gpt-4o-mini"
        AiProvider.ON_DEVICE -> "gemini-nano"
    }

    /**
     * A key travels with every request, so the address must be HTTPS. The one exception is a model running on the
     * person's own machine or network (localhost, a private address), which has no key to protect.
     */
    fun endpointProblem(baseUrl: String): String? {
        val u = runCatching { URI(baseUrl.trim()) }.getOrNull() ?: return "That address is not valid"
        val host = u.host ?: return "That address is not valid"
        return when (u.scheme?.lowercase()) {
            "https" -> null
            "http" -> if (isPrivateHost(host)) null else "Use https, or an address on your own network"
            else -> "That address is not valid"
        }
    }

    private fun isPrivateHost(h: String): Boolean =
        h == "localhost" || h.endsWith(".local") || h.startsWith("10.") || h.startsWith("192.168.") ||
            Regex("""^172\.(1[6-9]|2\d|3[01])\.""").containsMatchIn(h) || h == "127.0.0.1"

    fun jsonString(s: String): String = JSONObject.quote(s)

    fun build(cfg: AiConfig, key: String, system: String, user: String, maxTokens: Int): AiRequest {
        val base = cfg.baseUrl.trim().trimEnd('/')
        return when (cfg.provider) {
            AiProvider.ANTHROPIC -> AiRequest(
                url = "$base/v1/messages",
                headers = mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01", "content-type" to "application/json"),
                body = """{"model":${jsonString(cfg.model)},"max_tokens":$maxTokens,"system":${jsonString(system)},""" +
                    """"messages":[{"role":"user","content":${jsonString(user)}}]}"""
            )
            AiProvider.GEMINI -> AiRequest(
                // The model is part of the address. The key goes in a header, not the URL, so it does not end up in a log.
                url = "$base/models/${cfg.model.trim().removePrefix("models/")}:generateContent",
                headers = mapOf("x-goog-api-key" to key, "content-type" to "application/json"),
                body = """{"systemInstruction":{"parts":[{"text":${jsonString(system)}}]},""" +
                    """"contents":[{"role":"user","parts":[{"text":${jsonString(user)}}]}],""" +
                    """"generationConfig":{"maxOutputTokens":$maxTokens,"temperature":0${geminiThinking(cfg.model)}}}"""
            )
            AiProvider.OPENAI_COMPATIBLE -> AiRequest(
                url = "$base/chat/completions",
                headers = mapOf("Authorization" to "Bearer $key", "content-type" to "application/json"),
                body = """{"model":${jsonString(cfg.model)},"max_tokens":$maxTokens,"temperature":0,${thinkingOff(base, cfg.model)}""" +
                    """"messages":[{"role":"system","content":${jsonString(system)}},{"role":"user","content":${jsonString(user)}}]}"""
            )
            // Never sent over the network: [Nano] answers it on the phone.
            AiProvider.ON_DEVICE -> AiRequest(url = "", headers = emptyMap(), body = "")
        }
    }

    /**
     * Gemini 2.5 Flash "thinks" before answering, and the thinking counts against max_tokens, so a short answer could be
     * cut off before it started. For that model alone the thinking is switched off; other models are left as they are.
     */
    private fun thinkingOff(base: String, model: String): String =
        if (base.contains("generativelanguage.googleapis.com") && model.startsWith("gemini-2.5-flash")) """"reasoning_effort":"none",""" else ""

    /**
     * Gemini 2.5 models think first and the thinking counts against the output limit, so a short answer can be cut off
     * before it starts. Where the model supports a thinking budget, it is set to none; a model that rejects it is not given it.
     */
    private fun geminiThinking(model: String): String =
        if (model.contains("2.5") && model.contains("flash")) ""","thinkingConfig":{"thinkingBudget":0}""" else ""

    /** The reply's text, or null if the body is not in the shape the provider promises. */
    fun parse(cfg: AiConfig, body: String): String? = runCatching {
        val o = JSONObject(body)
        when (cfg.provider) {
            AiProvider.ANTHROPIC -> {
                val arr = o.optJSONArray("content") ?: return null
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotEmpty() } }
                    .joinToString("").ifBlank { null }
            }
            AiProvider.GEMINI -> {
                val parts = o.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return null
                (0 until parts.length()).mapNotNull { parts.optJSONObject(it)?.optString("text")?.takeIf { t -> t.isNotEmpty() } }
                    .joinToString("").ifBlank { null }
            }
            AiProvider.OPENAI_COMPATIBLE -> {
                val first = o.optJSONArray("choices")?.optJSONObject(0) ?: return null
                first.optJSONObject("message")?.optString("content")?.ifBlank { null }
            }
            AiProvider.ON_DEVICE -> null
        }
    }.getOrNull()

    /** A sentence for a failed call. The body is never echoed whole: it can contain the request. */
    fun errorMessage(code: Int, body: String): String = when {
        code == -1 -> "No connection to the model"
        code == -2 -> "That address is not allowed"
        code == 401 || code == 403 -> "The key was refused"
        code == 404 -> "The model or address was not found"
        code == 429 -> "The model is rate-limiting this key"
        code in 500..599 -> "The model service is having trouble"
        else -> runCatching { JSONObject(body).optJSONObject("error")?.optString("message") }.getOrNull()?.take(120)?.ifBlank { null }
            ?: "The model said no ($code)"
    }

    /** The JSON object in a reply, even if it is wrapped in a code fence or a sentence. */
    fun extractJson(reply: String): JSONObject? {
        val a = reply.indexOf('{'); val b = reply.lastIndexOf('}')
        if (a < 0 || b <= a) return null
        return runCatching { JSONObject(reply.substring(a, b + 1)) }.getOrNull()
    }
}
