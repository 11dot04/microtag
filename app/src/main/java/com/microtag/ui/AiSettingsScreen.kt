package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.microtag.ai.Ai
import com.microtag.ai.AiConfig
import com.microtag.ai.AiProtocol
import com.microtag.ai.AiProvider
import com.microtag.ai.Nano
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The AI helper's settings. Off until switched on and given a key. The key never leaves the phone except to the address
 * shown here, and is kept encrypted with the Android Keystore.
 */
@Composable
fun AiSettingsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    BackHandler(onBack = onBack)

    var cfg by remember { mutableStateOf(Ai.config(context)) }
    var hasKey by remember { mutableStateOf(Ai.hasKey(context)) }
    var keyText by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var nano by remember { mutableStateOf<Nano.State?>(null) }
    var nanoBytes by remember { mutableStateOf(0L) }
    val onDevice = cfg.provider == AiProvider.ON_DEVICE
    LaunchedEffect(cfg.provider) { if (onDevice) nano = Nano.state() }

    fun update(c: AiConfig) { cfg = c; Ai.save(context, c) }

    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle("AI")
        FormCaption("Optional. It helps write rules and shortens long chips. Nothing is sent until you turn it on, and only a scrubbed copy of a notification is ever sent: long numbers, emails and names are masked first.")
        FormGap(4)

        FormSwitch("Use AI", if (cfg.enabled && !hasKey && !onDevice) "Add a key below to finish" else null, cfg.enabled) { update(cfg.copy(enabled = it)) }

        FormLabel("Provider")
        FormWrap {
            AiProvider.values().forEach { p ->
                FormChoice(p.label, cfg.provider == p, {
                    if (cfg.provider != p) update(cfg.copy(provider = p, baseUrl = AiProtocol.defaultBase(p), model = AiProtocol.defaultModel(p)))
                })
            }
        }
        if (onDevice) {
            FormCaption("Gemini Nano runs on this phone through Android's AICore, so there is no key and nothing is sent anywhere. Its window is short, which suits writing a rule. It only answers while TAG is open, so shortening chips in the background may not work.")
            FormPlate {
                Column {
                    FormCaption(
                        when (nano) {
                            null -> "Checking this phone"
                            Nano.State.READY -> "Ready"
                            Nano.State.DOWNLOADABLE -> "Supported, but the model is not downloaded yet"
                            Nano.State.DOWNLOADING -> "Downloading" + if (nanoBytes > 0) ", ${nanoBytes / 1_000_000} MB so far" else ""
                            Nano.State.UNAVAILABLE -> "Not available on this phone. It needs a supported device, a locked bootloader and an up to date AICore."
                        },
                        color = TagColors.White
                    )
                    if (nano == Nano.State.DOWNLOADABLE) {
                        FormGap(8)
                        FormButton("Download", {
                            nano = Nano.State.DOWNLOADING; nanoBytes = 0
                            scope.launch { Nano.download { nanoBytes = it }; nano = Nano.state() }
                        }, filled = false)
                    }
                }
            }
        }
        if (cfg.provider == AiProvider.GEMINI) {
            FormCaption("Google's own Gemini API. A key from Google AI Studio works; the free tier is rate-limited. Any model name is accepted, including aliases such as gemini-flash-latest.")
        }
        if (cfg.provider == AiProvider.OPENAI_COMPATIBLE) {
            FormCaption("OpenAI, OpenRouter, or a model running on your own network all work here.")
            FormLabel("Address")
            FormField(cfg.baseUrl, { update(cfg.copy(baseUrl = it.trim())) }, "https://…", mono = true)
        }
        if (!onDevice) {
            FormLabel("Model")
            FormField(cfg.model, { update(cfg.copy(model = it.trim())) }, "model name", mono = true)
        }

        if (!onDevice) FormLabel("Key")
        if (onDevice) {
        } else if (hasKey) {
            FormPlate { FormCaption("A key is saved on this phone.", color = TagColors.White) }
            Row {
                FormButton("Replace", { hasKey = false }, filled = false)
                FormGapW()
                FormButton("Remove", { Ai.setKey(context, ""); hasKey = false; update(cfg.copy(enabled = false)) }, filled = false, danger = true)
            }
        } else {
            FormField(keyText, { keyText = it }, "Paste your key", mono = true, secret = true)
            FormButton("Save key", {
                if (keyText.isNotBlank()) { Ai.setKey(context, keyText); keyText = ""; hasKey = Ai.hasKey(context) }
            }, enabled = keyText.isNotBlank())
        }

        FormLabel("What it may do")
        FormSwitch("Shorten long chips", "Only for rules set to “Shorten with AI”.", cfg.condense) { update(cfg.copy(condense = it)) }
        FormSwitch("Help write rules", "Adds an “Ask AI” button to the rule builder.", cfg.ruleHelp) { update(cfg.copy(ruleHelp = it)) }

        FormLabel("Limit")
        FormWrap {
            listOf(10, 30, 100).forEach { n -> FormChoice("$n an hour", cfg.callsPerHour == n, { update(cfg.copy(callsPerHour = n)) }) }
        }

        FormGap(8)
        FormButton(if (testing) "Testing…" else "Test it", {
            testing = true; result = null
            scope.launch {
                val r = withContext(Dispatchers.IO) { runCatching { Ai.test(context) }.getOrNull() }
                testing = false
                failed = r == null || !r.ok
                result = if (r == null) "It could not be reached" else if (r.ok) "Working" else (r.error ?: "It did not answer")
            }
        }, enabled = !testing)
        result?.let { if (failed) FormNotice(it) else FormPlate { FormCaption(it, color = TagColors.White) } }
        MicroFooter("TAG_AI_CFG", Micro.Diamond)
        FormGap(24)
    }
}
