package com.microtag.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import com.microtag.R
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.microtag.ai.Ai
import com.microtag.ai.AiRuleHelper
import com.microtag.rules.AppIcons
import com.microtag.rules.NotificationSamples
import com.microtag.rules.NotificationShape
import com.microtag.rules.Redactor
import com.microtag.rules.RuleExport
import com.microtag.rules.RuleSuggester
import com.microtag.rules.SafeRegex
import com.microtag.rules.SeqStage
import com.microtag.rules.Sequence
import com.microtag.rules.UserRule
import com.microtag.rules.UserRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Seed notification passed from Logs to start a rule or exclusion. */
class RulePrefill(val pkg: String, val label: String, val title: String, val text: String, val ruleId: String? = null)

private sealed interface RulesPage {
    object Home : RulesPage
    object Pick : RulesPage
    object PickSeq : RulesPage
    object PickOngoing : RulesPage
    class Seq(val pkg: String, val label: String, val rule: UserRule?) : RulesPage
    class Build(val pkg: String, val label: String, val rule: UserRule?, val ongoing: Boolean = rule?.ongoing == true) : RulesPage
}

private data class PickApp(val pkg: String, val label: String)

/** User-defined rules flow: list, app picker, rule builder, and sequence builder. */
@Composable
fun RulesScreen(onBack: () -> Unit, onOpenAi: () -> Unit, prefill: RulePrefill? = null) {
    val context = LocalContext.current
    // Coming from a log entry, the builder opens straight away on that app and notification.
    var page by remember {
        mutableStateOf<RulesPage>(
            when {
                // "Not this one" from the log: that rule opens with the notification as a must-not-match.
                prefill?.ruleId != null -> UserRules.book(context).all().firstOrNull { it.id == prefill.ruleId }
                    ?.let { RulesPage.Build(it.pkg, it.appLabel, it) } ?: RulesPage.Build(prefill.pkg, prefill.label, null)
                prefill != null -> RulesPage.Build(prefill.pkg, prefill.label, null)
                else -> RulesPage.Home
            }
        )
    }
    var sample by remember { mutableStateOf(prefill) }
    BackHandler {
        when {
            // Back out of a builder opened from Logs goes back to Logs.
            sample != null -> onBack()
            page is RulesPage.Home -> onBack()
            page is RulesPage.Build && (page as RulesPage.Build).rule == null -> page = if ((page as RulesPage.Build).ongoing) RulesPage.PickOngoing else RulesPage.Pick
            page is RulesPage.Seq && (page as RulesPage.Seq).rule == null -> page = RulesPage.PickSeq
            else -> page = RulesPage.Home
        }
    }

    when (val p = page) {
        RulesPage.Home -> RulesHomePage(onBack, onOpenAi, onNew = { page = RulesPage.Pick }, onNewSequence = { page = RulesPage.PickSeq }, onNewOngoing = { page = RulesPage.PickOngoing },
            onEdit = { r -> page = if (r.isSequence) RulesPage.Seq(r.pkg, r.appLabel, r) else RulesPage.Build(r.pkg, r.appLabel, r) })
        RulesPage.PickSeq -> RuleAppPicker({ page = RulesPage.Home }) { e -> page = RulesPage.Seq(e.pkg, e.label, null) }
        is RulesPage.Seq -> SequenceBuilderPage(p.pkg, p.label, p.rule, onDone = { page = RulesPage.Home })
        RulesPage.Pick -> RuleAppPicker({ page = RulesPage.Home }) { e -> page = RulesPage.Build(e.pkg, e.label, null) }
        RulesPage.PickOngoing -> RuleAppPicker({ page = RulesPage.Home }) { e -> page = RulesPage.Build(e.pkg, e.label, null, ongoing = true) }
        is RulesPage.Build -> RuleBuilderPage(p.pkg, p.label, p.rule, sample?.takeIf { it.pkg == p.pkg }, p.ongoing, onDone = { sample = null; page = RulesPage.Home })
    }
}

// ---- home

@Composable
private fun RulesHomePage(onBack: () -> Unit, onOpenAi: () -> Unit, onNew: () -> Unit, onNewSequence: () -> Unit, onNewOngoing: () -> Unit, onEdit: (UserRule) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val settings = remember { TagSettings(context) }
    val book = remember { UserRules.book(context) }
    var version by remember { mutableIntStateOf(0) }
    val rules = remember(version) { book.all() }
    val aiOn = remember(version) { Ai.ready(context) }
    var splitWhole by remember { mutableStateOf(Rect.Zero) }
    var splitLeading by remember { mutableStateOf(Rect.Zero) }
    var splitTrailing by remember { mutableStateOf(Rect.Zero) }
    var showIntro by remember { mutableStateOf(false) }
    var introAll by remember { mutableStateOf(false) }

    LaunchedEffect(splitWhole, splitLeading, splitTrailing) {
        if (!settings.rulesIntroSeen && !showIntro && splitWhole != Rect.Zero && splitLeading != Rect.Zero && splitTrailing != Rect.Zero) {
            introAll = false
            showIntro = true
        }
    }

    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle("Rules")
        FormCaption("Your own rules, per app. When a notification matches, TAG shows what you chose instead of leaving it alone. They run before the built-in ones.")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            FormSplitButton(
                "New rule", onNew,
                listOf("New ongoing" to onNewOngoing, "New sequence" to onNewSequence),
                onBounds = { w, l, t -> splitWhole = w; splitLeading = l; splitTrailing = t }
            )
            FormGapW()
            FormButton(if (aiOn) "AI · On" else "AI · Off", onOpenAi, filled = false)
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.size(46.dp).clip(CircleShape).background(TagColors.Surface)
                    .clickable {
                        view.tick(Tick.Press)
                        if (splitWhole != Rect.Zero && splitLeading != Rect.Zero && splitTrailing != Rect.Zero) {
                            introAll = true
                            showIntro = true
                        }
                    }
                    .semantics { contentDescription = "About rule types" },
                contentAlignment = Alignment.Center
            ) {
                Text("?", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = TagColors.White))
            }
        }
        if (rules.isEmpty()) {
            FormPlate { FormCaption("No rules yet. Pick an app, tap the words you want on the chip, and you are done.") }
        } else {
            rules.forEach { r ->
                FormPlate(onClick = { onEdit(r) }) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        RuleAppGlyph(r.pkg, 36)
                        FormGapW(12)
                        Column(Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                listOf(r.appLabel, r.name).filter { it.isNotBlank() }.joinToString(" · "),
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TagColors.White)
                            )
                            Text(if (r.isSequence) "Sequence · " + r.stages.joinToString(" → ") { it.label } else if (r.ongoing) "Ongoing · " + r.regex else r.regex, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FormMono)
                            if (r.contributed) Text("Shared", style = FormMono)
                        }
                        TagSwitch(r.enabled, { book.setEnabled(r.id, it); version++ })
                    }
                }
            }
        }
        FormGap(24)
    }

    if (showIntro && splitWhole != Rect.Zero && splitLeading != Rect.Zero && splitTrailing != Rect.Zero) {
        RulesIntroSheet(
            whole = splitWhole,
            leading = splitLeading,
            trailing = splitTrailing,
            allThree = introAll,
            onDismiss = {
                settings.rulesIntroSeen = true
                showIntro = false
            }
        )
    }
}

// ---- app picker

@Composable
private fun RuleAppPicker(onBack: () -> Unit, onPick: (PickApp) -> Unit) {
    val context = LocalContext.current
    BackHandler(onBack = onBack)
    var apps by remember { mutableStateOf<List<PickApp>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    val recent = remember { NotificationSamples.apps().filter { it.first != context.packageName } }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .distinctBy { it.first }.filter { it.first != context.packageName }
                .map { PickApp(it.first, it.second) }.sortedBy { it.label.lowercase() }
        }
    }
    fun labelOf(pkg: String) = apps.firstOrNull { it.pkg == pkg }?.label
        ?: runCatching { context.packageManager.getApplicationLabel(context.packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    SubScreen(onBack, spacing = 10.dp) {
        FormGap(12)
        FormTitle("Which app?")
        FormField(query, { query = it }, "Search apps")
        if (query.isBlank() && recent.isNotEmpty()) {
            FormLabel("Seen lately")
            FormCaption("From the log, newest first, so you can build from a real notification.")
            recent.take(8).forEach { (pkg, n) -> RuleAppRow(pkg, labelOf(pkg), "$n notification" + if (n == 1) "" else "s") { onPick(PickApp(pkg, labelOf(pkg))) } }
        }
        FormLabel(if (query.isBlank()) "All apps" else "Matches")
        val shown = apps.filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
        shown.forEach { RuleAppRow(it.pkg, it.label, null) { onPick(it) } }
        if (apps.isEmpty()) FormCaption("Loading apps…")
        FormGap(24)
    }
}

@Composable
private fun RuleAppRow(pkg: String, label: String, sub: String?, onClick: () -> Unit) {
    FormPlate(onClick = onClick) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RuleAppGlyph(pkg, 32, colour = true)
            FormGapW(12)
            Column {
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TagColors.White))
                if (sub != null) Text(sub, style = FormMono)
            }
        }
    }
}

/** The app's icon as the chip will draw it: a one-colour glyph, in the ink colour. */
@Composable
private fun RuleAppGlyph(pkg: String, size: Int, colour: Boolean = false) {
    val context = LocalContext.current
    // Rendered off the main thread so a few hundred rows do not stall the list.
    val bmp by produceState<android.graphics.Bitmap?>(null, pkg) {
        value = withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { if (colour) AppIcons.colour(context, pkg) else AppIcons.render(context, pkg) }.getOrNull() }
    }
    if (colour) {
        // The picker shows the app as it really looks, for recognition.
        Box(Modifier.size(size.dp).clip(CircleShape).background(TagColors.Black), contentAlignment = Alignment.Center) {
            bmp?.let { b -> Image(b.asImageBitmap(), null, Modifier.size(size.dp)) }
        }
    } else {
        Box(Modifier.size(size.dp).clip(CircleShape).background(TagColors.Black), contentAlignment = Alignment.Center) {
            bmp?.let { b -> Image(b.asImageBitmap(), null, Modifier.size((size * 0.75f).dp), colorFilter = ColorFilter.tint(TagColors.White)) }
        }
    }
}

// ---- builder

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun RuleBuilderPage(pkg: String, label: String, existing: UserRule?, prefill: RulePrefill?, ongoing: Boolean, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val book = remember { UserRules.book(context) }
    // Back with unsaved changes asks first; the handler is installed below, once the draft exists.

    // What this app has sent lately, plus one the person types or pastes.
    val seen = remember {
        // The log entry comes first, so it is the sample that is picked when the builder opens.
        // An ongoing rule is built from the app's persistent notification, so only those are offered .
        val recent = NotificationSamples.history(pkg).let { all -> if (ongoing) all.filter { it.ongoing } else all }
        val fromLog = prefill?.let { p ->
            val shape = recent.firstOrNull { com.microtag.core.MicrotagLog.sanitize(it.title) == p.title && com.microtag.core.MicrotagLog.sanitize(it.text) == p.text }?.shape ?: NotificationShape.NONE
            listOf(AiRuleHelper.Sample(p.title, p.text, shape))
        }.orEmpty()
        fromLog + recent.map { AiRuleHelper.Sample(it.title, it.text, it.shape) }
            .filterNot { s -> prefill != null && com.microtag.core.MicrotagLog.sanitize(s.title) == prefill.title && com.microtag.core.MicrotagLog.sanitize(s.text) == prefill.text }
    }
    var manualTitle by remember { mutableStateOf("") }
    var manualText by remember { mutableStateOf("") }
    val samples = remember(manualTitle, manualText, seen) {
        seen + if (manualTitle.isNotBlank() || manualText.isNotBlank()) listOf(AiRuleHelper.Sample(manualTitle, manualText)) else emptyList()
    }
    var chosen by remember { mutableIntStateOf(0) }
    val sample = samples.getOrNull(chosen.coerceAtMost((samples.size - 1).coerceAtLeast(0)))
    val picks = remember { mutableStateListOf<String>() }
    // Typing a sample of your own selects it.
    LaunchedEffect(manualTitle.isNotBlank() || manualText.isNotBlank()) {
        if (manualTitle.isNotBlank() || manualText.isNotBlank()) { chosen = seen.size; picks.clear() }
    }

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var regex by remember { mutableStateOf(existing?.regex ?: "") }
    var pill by remember { mutableStateOf(existing?.pill ?: "$1") }
    var field by remember { mutableStateOf(existing?.field ?: UserRule.Field.BOTH) }
    var pillMode by remember { mutableStateOf(existing?.pillMode ?: UserRule.PillMode.FIT) }
    var iconMode by remember { mutableStateOf(existing?.iconMode?.let { if (it == UserRule.IconMode.NONE) UserRule.IconMode.BUILTIN else it } ?: UserRule.IconMode.APP) }
    var materialName by remember { mutableStateOf(if (existing?.iconMode == UserRule.IconMode.MATERIAL) existing.iconName else "") }
    var materialStatus by remember { mutableStateOf<String?>(null) }
    var materialBusy by remember { mutableStateOf(false) }
    var timeout by remember { mutableIntStateOf(if (ongoing) 0 else existing?.timeoutSeconds ?: 15) }
    var ignoreCase by remember { mutableStateOf(existing?.ignoreCase ?: true) }
    var note by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var asking by remember { mutableStateOf(false) }

    val aiReady = remember { Ai.ready(context) && Ai.config(context).ruleHelp }
    val aiPills = remember { Ai.ready(context) }

    // The chat with the helper, and the notifications the person said must not match.
    val chat = remember { mutableStateListOf<AiRuleHelper.Turn>() }
    val negatives = remember { mutableStateListOf<AiRuleHelper.Sample>() }
    var message by remember { mutableStateOf("") }
    var moreSamples by remember { mutableStateOf(false) }
    var typeOwn by remember { mutableStateOf(false) }
    var tapOpen by remember { mutableStateOf(!aiReady) }
    var tweakOpen by remember { mutableStateOf(false) }

    fun draft() = UserRule(
        id = existing?.id ?: java.util.UUID.randomUUID().toString().take(8), pkg = pkg, appLabel = label, name = name.trim(),
        regex = regex, pill = pill, field = field, timeoutSeconds = timeout, ignoreCase = ignoreCase, iconMode = iconMode,
        iconName = if (iconMode == UserRule.IconMode.MATERIAL && materialName.isNotBlank()) materialName else existing?.takeIf { it.iconMode != UserRule.IconMode.MATERIAL }?.iconName ?: "ic_capsule_bolt", pillMode = pillMode, enabled = existing?.enabled ?: true,
        createdAt = existing?.createdAt ?: System.currentTimeMillis(), contributed = existing?.contributed ?: false, ongoing = ongoing
    )

    /** One turn of the chat: the message goes with the chat so far, the current rule and the samples. */
    fun ask(text: String) {
        if (asking || text.isBlank()) return
        val before = chat.toList()
        chat.add(AiRuleHelper.Turn(true, text.trim()))
        message = ""; asking = true; problem = null
        val positive = (listOfNotNull(sample) + samples.filter { it !== sample }).filter { s -> negatives.none { it.target == s.target } }.take(5)
        val req = AiRuleHelper.Request(
            label, pkg, positive = positive, negative = negatives.toList(), wanted = text.trim(),
            history = before, current = if (regex.isNotBlank()) regex to pill else null
        )
        scope.launch {
            val a = withContext(Dispatchers.IO) { runCatching { Ai.suggestRule(req) }.getOrNull() }
            asking = false
            when (a) {
                is AiRuleHelper.Answer.Ok -> {
                    regex = a.regex; pill = a.pill; field = UserRule.Field.BOTH; note = null
                    chat.add(AiRuleHelper.Turn(false, a.explain.ifBlank { "Updated the pattern." }))
                }
                is AiRuleHelper.Answer.Failed -> chat.add(AiRuleHelper.Turn(false, "I couldn’t make that work. ${a.message}"))
                null -> chat.add(AiRuleHelper.Turn(false, "I couldn’t reach the AI."))
            }
        }
    }

    // Arriving from a log entry that a rule promoted wrongly: it is a must-not-match, and the helper is asked to fix the rule.
    LaunchedEffect(Unit) {
        if (prefill?.ruleId != null && sample != null) {
            negatives.add(sample)
            if (aiReady) ask("That notification must not match: ${sample.target.take(120)}")
        }
    }

    val rule = draft()
    val err = remember(regex, pill, field, ignoreCase) { if (regex.isBlank()) null else book.validate(rule) }
    val ruleOk = regex.isNotBlank() && err == null

    // Edits not saved yet: Back asks before throwing them away.
    val baseline = remember { draft().copy(id = "", createdAt = 0L) }
    val dirty = draft().copy(id = "", createdAt = 0L) != baseline
    var confirmDiscard by remember { mutableStateOf(false) }
    var deleteArmed by remember { mutableStateOf(false) }
    val leave: () -> Unit = { if (dirty) { confirmDiscard = true } else { onDone() } }
    BackHandler(onBack = leave)
    if (confirmDiscard) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = TagColors.Surface, shape = RoundedCornerShape(28.dp),
            titleContentColor = TagColors.White, textContentColor = TagColors.Outline,
            title = { Text("Discard changes?", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 20.sp)) },
            text = { Text("This rule has changes that are not saved.", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp)) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { confirmDiscard = false; onDone() }) { Text("Discard", color = TagColors.Signal, fontWeight = FontWeight.Bold) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing", color = TagColors.Lime, fontWeight = FontWeight.Bold) } }
        )
    }
    val save = {
        val e = book.upsert(draft())
        if (e == null) onDone() else problem = e
    }
    val previewMode = if (pillMode == UserRule.PillMode.AI) UserRule.PillMode.FIT else pillMode
    val previewText = if (ruleOk) sample?.let { book.preview(rule.copy(pillMode = previewMode), it.title, it.text, shape = it.shape) } else null
    // Ready-made rules for the notification in use: from how it was posted and from what its words contain.
    val smart = remember(sample) { sample?.let { RuleSuggester.presets(it.title, it.text, it.shape) }.orEmpty() }

    val madeCount = if (ruleOk) samples.count { book.preview(rule.copy(pillMode = previewMode), it.title, it.text) != null } else 0
    SubScreen(
        leave, spacing = 10.dp,
        header = {
            // The chip as it will look, always in view: whatever is changed below shows here at once.
            ChipPreview(pkg, iconMode, previewText, materialName, materialBusy)
        },
        action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existing != null) {
                    FloatingButton(
                        filled = deleteArmed, accent = if (deleteArmed) TagColors.Signal else TagColors.Lime,
                        onAccent = if (deleteArmed) TagColors.OnSignal else TagColors.White,
                        onClick = { if (deleteArmed) { book.delete(existing.id); onDone() } else deleteArmed = true }
                    ) { tint -> TagIcon(R.drawable.ic_trash, tint, size = 26.dp) }
                }
                FloatingButton(
                    filled = true, modifier = Modifier.alpha(if (regex.isNotBlank()) 1f else 0.4f),
                    onClick = { if (regex.isNotBlank()) save() }
                ) { tint -> TagIcon(R.drawable.ic_check, tint, size = 26.dp) }
            }
        }
    ) {
        FormGap(12)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RuleAppGlyph(pkg, 44)
            FormGapW(12)
            Column { ScreenTitleSmall(label); Text(if (ongoing) "ongoing · $pkg" else pkg, style = FormMono) }
        }

        // ---- 01 sample
        StepHeader("01", "Sample", if (seen.isEmpty()) "none logged" else "${seen.size} logged")
        if (sample == null) {
            FormCaption(if (ongoing) "No ongoing notification from this app is in the log. Start the thing (a timer, a download, a ride), then come back, or type one below." else if (com.microtag.core.MicrotagLog.enabled) "Nothing from this app is in the log yet. Let it send one, then come back, or type one below." else "Logging is off, so nothing is kept. Turn it on in Logs, or type a sample below.")
        } else {
            FormPlate {
                Column {
                    QuietTag("using this one")
                    FormGap(6)
                    Text(
                        sample.title.ifBlank { "(no title)" }, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TagColors.White)
                    )
                    Text(sample.text, maxLines = 5, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeightStyle = TagLines, lineHeight = 19.sp, color = TagColors.Outline))
                }
            }
        }
        FormWrap {
            if (samples.size > 1) FormChoice(if (moreSamples) "Hide others" else "Others (${samples.size - 1})", moreSamples, { moreSamples = !moreSamples })
            FormChoice(if (typeOwn) "Hide" else "Type your own", typeOwn, { typeOwn = !typeOwn })
        }
        Reveal(moreSamples && samples.size > 1) {
            samples.forEachIndexed { i, s ->
                if (i != chosen) FormPlate(onClick = { chosen = i; picks.clear(); moreSamples = false }) {
                    Column {
                        Text(s.title.ifBlank { "(no title)" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White))
                        Text(s.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeightStyle = TagLines, lineHeight = 18.sp, color = TagColors.Outline))
                    }
                }
            }
        }
        Reveal(typeOwn) {
            FormField(manualTitle, { manualTitle = it }, "A title")
            FormField(manualText, { manualText = it }, "…and its text", singleLine = false, minHeight = 72)
        }

        // ---- 02 rule
        if (sample != null) {
            StepHeader("02", "Describe it", if (smart.isNotEmpty()) "pick, ask or tap" else if (aiReady) "ask, then refine" else "tap the words")
            if (smart.isNotEmpty()) {
                // Quick picks. Each one was run on this very notification, so every one of them gives a chip.
                FormCaption("Quick picks for this notification")
                FormWrap {
                    smart.forEach { p ->
                        // A long value would make a long chip; the full text still shows in the result below.
                        val shown = if (p.value.length > 22) p.value.take(21).trimEnd() + "…" else p.value
                        FormChoice("${p.label} · $shown", regex == p.regex && field == p.field && pill == p.pill, {
                            regex = p.regex; pill = p.pill; field = p.field; note = p.explain; problem = null
                            if (name.isBlank()) name = p.label
                        })
                    }
                }
                FormGap(4)
            }
            if (aiReady) {
                // A chat, so follow-ups work: the helper sees the conversation, the rule so far and the samples each time.
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chat.isEmpty()) {
                        if (smart.isEmpty()) {
                            // Nothing in the notification suggested itself, so the helper offers the starting points.
                            ChatBubble(false, "What should the chip show? For example “the minutes left”, “the amount” or “who it is from”.")
                            FormWrap {
                                listOf(
                                    "The most important number" to "Show the most important number",
                                    "Who it’s from" to "Show who it is from",
                                    "Time left" to "Show the time left"
                                ).forEach { (shown, sent) -> FormChoice(shown, false, { ask(sent) }) }
                            }
                        } else {
                            // The quick picks above are the suggestions; this is only the way to ask for something else.
                            FormCaption("None of these? Describe it in your own words and the AI will build it.", color = TagColors.Dim)
                        }
                    }
                    chat.forEach { ChatBubble(it.fromPerson, it.text) }
                    if (asking) {
                        // Expressive's loading indicator: a shape that morphs while the helper thinks.
                        Box(
                            Modifier.clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp))
                                .background(TagColors.Surface).padding(horizontal = 18.dp, vertical = 10.dp)
                        ) { androidx.compose.material3.LoadingIndicator(Modifier.size(34.dp), color = TagColors.Lime) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            FormField(message, { message = it }, if (chat.isEmpty()) "Describe it" else "Reply, e.g. “only the number, not the unit”")
                        }
                        FormGapW(8)
                        FormButton("Send", { ask(message) }, enabled = message.isNotBlank() && !asking)
                    }
                }
                FormGap(2)
                Collapsible("Or tap the words yourself", tapOpen, { tapOpen = !tapOpen }) { TapWords(sample, picks, onBuild = { s ->
                    if (s == null) { problem = "That didn’t work from those words. Try different ones, or type the rule yourself." }
                    else { regex = s.regex; pill = s.pill; note = s.explain; problem = null; field = UserRule.Field.BOTH }
                }) }
            } else {
                TapWords(sample, picks, onBuild = { s ->
                    if (s == null) { problem = "That didn’t work from those words. Try different ones, or type the rule yourself."; note = null }
                    else { regex = s.regex; pill = s.pill; note = s.explain; problem = null; field = UserRule.Field.BOTH }
                })
                FormCaption("Turn on the AI helper in the AI settings to describe it in your own words instead.", color = TagColors.Dim)
            }
        } else {
            // No sample yet: the step stays in place, dimmed, so the three-step flow is always visible.
            StepHeader("02", "Describe it", "needs a sample first", Modifier.alpha(0.4f))
        }

        note?.let { FormCaption(it, color = TagColors.White) }
        problem?.let { FormNotice(it) }
        err?.let { FormNotice(it) }
        if (deleteArmed) FormCaption("Tap the bin again to delete this rule.", color = TagColors.Dim)

        // The test: every sample through the rule, and a way to say "not this one" so the helper can fix it.
        if (ruleOk && samples.isNotEmpty()) {
            StepHeader("03", "Check", "$madeCount of ${samples.size} make a chip")
            FormPlate {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    samples.forEach { smp ->
                        val out = book.preview(rule.copy(pillMode = previewMode), smp.title, smp.text)
                        val isNeg = negatives.any { it.target == smp.target }
                        val good = if (isNeg) out == null else out != null
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                out ?: "no match", modifier = Modifier.width(96.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (!good) TagColors.Signal else if (out != null) TagColors.AccentText else TagColors.Dim)
                            )
                            Text(smp.target, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FormMono, modifier = Modifier.weight(1f))
                            if (isNeg || (aiReady && out != null)) {
                                Text(
                                    if (isNeg) "UNDO" else "NOT THIS",
                                    Modifier.clickable {
                                        if (isNeg) negatives.removeAll { it.target == smp.target }
                                        else { negatives.add(smp); ask("That notification must not match: ${smp.target.take(120)}") }
                                    }.padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
                                    style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.2.sp, color = if (isNeg) TagColors.Signal else TagColors.AccentText)
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- 04 appearance
        StepHeader(if (ruleOk && samples.isNotEmpty()) "04" else "03", "Look", "name, icon, length")
        FormField(name, { name = it }, "A name (optional)")
        FormLabel("Icon")
        // Every notification needs a small icon, so there is no "none": the chip is the icon and the text.
        val icons = listOf(UserRule.IconMode.APP, UserRule.IconMode.BUILTIN, UserRule.IconMode.MATERIAL)
        TagSegments(listOf("App’s icon", "TAG’s bolt", "Material"), icons.indexOf(iconMode).coerceAtLeast(0), { iconMode = icons[it] })
        if (iconMode == UserRule.IconMode.MATERIAL) {
            fun choose(raw: String) {
                val n = raw.trim().lowercase().replace(' ', '_')
                if (materialBusy || n.isEmpty()) return
                materialName = n
                materialBusy = true; materialStatus = "Downloading…"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { com.microtag.rules.MaterialIcons.fetch(context, n) }
                    materialStatus = when (r) {
                        is com.microtag.rules.MaterialIcons.Fetch.Ok -> null
                        is com.microtag.rules.MaterialIcons.Fetch.NotFound -> { materialName = ""; "There is no icon called “$n”. Names are on fonts.google.com/icons, in lower case with underscores." }
                        is com.microtag.rules.MaterialIcons.Fetch.Failed -> { materialName = ""; r.why + ", so nothing was saved. Try again when you are online." }
                    }
                    materialBusy = false
                }
            }
            MaterialIconPicker(
                label = label, pkg = pkg, sampleTitle = sample?.title.orEmpty(), sampleText = sample?.text.orEmpty(),
                materialName = materialName, status = materialStatus, onChoose = { choose(it) }
            )
        }
        FormLabel("Chip length")
        val modes = buildList { add(UserRule.PillMode.FIT); add(UserRule.PillMode.EXACT); if (aiPills || pillMode == UserRule.PillMode.AI) add(UserRule.PillMode.AI) }
        TagSegments(modes.map { when (it) { UserRule.PillMode.FIT -> "Fit"; UserRule.PillMode.EXACT -> "Exact"; UserRule.PillMode.AI -> "AI" } }, modes.indexOf(pillMode).coerceAtLeast(0), { pillMode = modes[it] })
        FormCaption(when (pillMode) {
            UserRule.PillMode.FIT -> "Cut to whole words so it fits the chip."
            UserRule.PillMode.EXACT -> "Show as written, up to ${com.microtag.rules.UserRuleBook.EXACT_CAP} characters."
            UserRule.PillMode.AI -> "Cut now, then replaced by a shorter version from the AI a moment later."
        })
        if (ongoing) {
            FormLabel("Stays up")
            FormCaption("As long as the app's notification does. The chip updates as it changes, at most every few seconds, and goes when the app takes it down.")
        } else {
            FormLabel("Stays up")
            FormWrap { listOf(10, 15, 30, 60, 0).forEach { s -> FormChoice(if (s == 0) "Until gone" else "$s s", timeout == s, { timeout = s }) } }
        }

        // ---- advanced
        FormGap(4)
        Collapsible("Advanced", tweakOpen, { tweakOpen = !tweakOpen }) {
            FormLabel("Pattern")
            FormField(regex, { regex = it; note = null }, "What to look for", mono = true, singleLine = false, minHeight = 64)
            FormLabel("Chip text")
            FormField(pill, { pill = it }, "e.g. \$1 or \$1 left", mono = true)
            FormCaption("\$1, \$2 … are the bracketed parts of the pattern.")
            FormLabel("Look in")
            // Sender and Chat read the notification's own structure; they are offered where it has them.
            val fields = buildList {
                add(UserRule.Field.TITLE); add(UserRule.Field.TEXT); add(UserRule.Field.BOTH)
                if (sample?.shape?.sender?.isNotBlank() == true || field == UserRule.Field.SENDER) add(UserRule.Field.SENDER)
                if (sample?.shape?.conversation?.isNotBlank() == true || field == UserRule.Field.CONVERSATION) add(UserRule.Field.CONVERSATION)
            }
            TagSegments(
                fields.map { when (it) { UserRule.Field.TITLE -> "Title"; UserRule.Field.TEXT -> "Text"; UserRule.Field.BOTH -> "Both"; UserRule.Field.SENDER -> "Sender"; UserRule.Field.CONVERSATION -> "Chat" } },
                fields.indexOf(field).coerceAtLeast(0), { field = fields[it] }
            )
            FormSwitch("Ignore capital letters", null, ignoreCase) { ignoreCase = it }
            FormLabel("Share")
            FormCaption("Think others would want it? This opens a ready-filled issue on the project’s GitHub page. Numbers, emails and names in the sample are masked first, and nothing is sent until you press Submit there.")
            FormButton("Contribute this rule", {
                val r = draft()
                val e = book.upsert(r)
                if (e != null) problem = e else {
                    book.markContributed(r.id)
                    val url = RuleExport.issueUrl(r, sample?.let { Redactor.redact(it.target) })
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { problem = "No browser to open it with" }
                }
            }, filled = false, enabled = regex.isNotBlank())
        }
        MicroFooter("TAG_RULE", Micro.Diamond)
        FormGap(28)
    }
}

private fun sampleWords(sample: AiRuleHelper.Sample): List<String> =
    "${sample.title} ${sample.text}".trim().split(Regex("""\s+""")).map { it.trim(',', '.', ';', ':', '!', '?', '(', ')', '"', '\'') }.filter { it.isNotEmpty() }.distinct().take(60)

/** Tap up to three words from the sample to build a rule without the AI. */
@Composable
private fun TapWords(sample: AiRuleHelper.Sample, picks: androidx.compose.runtime.snapshots.SnapshotStateList<String>, button: String = "Build rule", onBuild: (RuleSuggester.Suggestion?) -> Unit) {
    val words = remember(sample) { sampleWords(sample) }
    FormCaption("Tap what you want on the chip.", color = TagColors.Outline)
    FormWrap {
        words.forEach { w ->
            FormChoice(w, w in picks, { if (w in picks) picks.remove(w) else if (picks.size < 3) picks.add(w) })
        }
    }
    Row {
        FormButton(button, { onBuild(RuleSuggester.suggest(sample.target, picks.toList())) }, enabled = picks.isNotEmpty())
    }
}

/** A chat bubble: the person's in the accent, the helper's on a plate. */
@Composable
private fun ChatBubble(fromPerson: Boolean, text: String, dim: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (fromPerson) Arrangement.End else Arrangement.Start) {
        Text(
            text,
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = if (fromPerson) 20.dp else 6.dp, bottomEnd = if (fromPerson) 6.dp else 20.dp))
                .background(if (fromPerson) TagColors.Lime else TagColors.Surface)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            style = TextStyle(
                fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeightStyle = TagLines, lineHeight = 21.sp,
                color = if (fromPerson) TagColors.OnLime else if (dim) TagColors.Outline else TagColors.White
            )
        )
    }
}

/** The chip as it will look in the status bar: the icon, then the text the rule made from the sample. */
@Composable
private fun ChipPreview(pkg: String, iconMode: UserRule.IconMode, text: String?, materialName: String = "", downloading: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.clip(CircleShape).background(TagColors.Black).border(2.dp, TagColors.Outline, CircleShape).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (iconMode) {
                UserRule.IconMode.APP -> RuleAppGlyph(pkg, 24)
                UserRule.IconMode.BUILTIN -> TagIcon(R.drawable.ic_capsule_bolt, TagColors.White, size = 22.dp)
                UserRule.IconMode.MATERIAL -> {
                    val ctx = LocalContext.current
                    val bmp by produceState<android.graphics.Bitmap?>(null, materialName, downloading) {
                        value = withContext(kotlinx.coroutines.Dispatchers.IO) { com.microtag.rules.MaterialIcons.bitmap(ctx, materialName) }
                    }
                    if (bmp != null) Image(bmp!!.asImageBitmap(), null, Modifier.size(22.dp), colorFilter = ColorFilter.tint(TagColors.White))
                    else TagIcon(R.drawable.ic_capsule_bolt, TagColors.White, size = 22.dp)
                }
                UserRule.IconMode.NONE -> {}
            }
            FormGapW(8)
            Text(
                text ?: "–", maxLines = 1,
                style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (text != null) TagColors.White else TagColors.Dim)
            )
        }
    }
}

/** A section that opens and closes. */
@Composable
private fun Collapsible(title: String, open: Boolean, onToggle: () -> Unit, content: @Composable () -> Unit) {
    // Uses the inner reveal's size animation; pre-measuring content causes a crash.
    val view = LocalView.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .clip(TagShapes.Big)
            .background(TagColors.Surface)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { view.tick(Tick.Press); onToggle() }
                .padding(horizontal = 22.dp, vertical = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, Modifier.weight(1f), style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 19.sp, color = TagColors.White))
            TagIcon(R.drawable.ic_chevron_right, TagColors.Lime, Modifier.rotate(if (open) 90f else 0f), 22.dp)
        }
        Reveal(open) {
            androidx.compose.runtime.CompositionLocalProvider(LocalFormWell provides true) {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
            }
        }
    }
}

/** Content that slides open and closed on the app's springs. */
@Composable
private fun Reveal(visible: Boolean, content: @Composable () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(
        visible,
        enter = androidx.compose.animation.expandVertically(TagMotion.spatial()) + androidx.compose.animation.fadeIn(TagMotion.effects()),
        exit = androidx.compose.animation.shrinkVertically(TagMotion.fastEffects()) + androidx.compose.animation.fadeOut(TagMotion.fastEffects())
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun ScreenTitleSmall(text: String) {
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Black, fontSize = 28.sp, color = TagColors.White))
}

/** Small uppercase label for metadata next to a control. */
@Composable
private fun QuietTag(text: String, color: Color = TagColors.Dim, modifier: Modifier = Modifier) {
    Text(text.uppercase(), modifier = modifier, style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.2.sp, color = color))
}

// ---- sequence builder

/** [auto] is true while the pattern is still auto-generated; [picks] are tapped sample words. */
private data class StageDraft(
    val label: String, val regex: String, val icon: String = "", val sample: AiRuleHelper.Sample? = null,
    val auto: Boolean = false, val picks: List<String> = emptyList()
)

@Composable
private fun TextAction(text: String, color: Color = TagColors.AccentText, onClick: () -> Unit) {
    Text(
        text, Modifier.clickable(onClick = onClick).padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
        style = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = color)
    )
}

/** Per-stage Material icon selector; blank inherits the sequence icon. */
@Composable
private fun StageIconField(label: String, pkg: String, sample: AiRuleHelper.Sample?, current: String, onSet: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf(false) }
    val isDefault = current.isBlank()
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            QuietTag("icon", modifier = Modifier.alignByBaseline())
            FormGapW(8)
            Text(
                current.replace('_', ' ').ifBlank { "the sequence's" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(
                    fontFamily = Montserrat,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (isDefault) TagColors.Outline else TagColors.White
                ),
                modifier = Modifier
                    .alignByBaseline()
                    .clip(CircleShape)
                    .background(if (LocalFormWell.current) TagColors.Black else TagColors.Surface)
                    .border(1.dp, TagColors.Outline.copy(alpha = 0.28f), CircleShape)
                    .clickable { open = !open }
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        if (current.isNotBlank()) TextAction("RESET") { onSet(""); status = null }
        TextAction(if (open) "DONE" else "CHANGE") { open = !open }
    }
    if (!open) return
    MaterialIconPicker(
        label = label, pkg = pkg, sampleTitle = sample?.title.orEmpty(), sampleText = sample?.text.orEmpty(),
        materialName = current, status = status, hint = false,
        onChoose = { raw ->
            val n = raw.trim().lowercase().replace(' ', '_')
            if (!busy && n.isNotEmpty()) {
                onSet(n); busy = true; status = "Downloading…"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { com.microtag.rules.MaterialIcons.fetch(context, n) }
                    status = when (r) {
                        is com.microtag.rules.MaterialIcons.Fetch.Ok -> null
                        is com.microtag.rules.MaterialIcons.Fetch.NotFound -> { onSet(""); "There is no icon called “$n”. Names are on fonts.google.com/icons, in lower case with underscores." }
                        is com.microtag.rules.MaterialIcons.Fetch.Failed -> { onSet(""); r.why + ", so nothing was saved. Try again when you are online." }
                    }
                    busy = false
                }
            }
        }
    )
}

/** The progress chip as it will look at the stage the replay ends on: icon, stage name, and one segment per stage. */
@Composable
private fun SeqPreview(pkg: String, stage: String?, filled: Int, total: Int) {
    Column {
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(CircleShape).background(TagColors.Black).border(2.dp, TagColors.Outline, CircleShape).padding(start = 8.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RuleAppGlyph(pkg, 24)
                    FormGapW(8)
                    Text(
                        stage ?: "–", maxLines = 1,
                        style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (stage != null) TagColors.White else TagColors.Dim)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(total.coerceAtLeast(1)) { k ->
                    Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (k < filled) TagColors.Lime else TagColors.Outline.copy(alpha = 0.35f)))
                }
            }
        }
    }
}

/** The words of a sample as they read, each one tappable: the picked ones are what the step looks for. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun SentenceWords(sample: AiRuleHelper.Sample, picks: List<String>, onPicked: (List<String>, List<String>) -> Unit) {
    val words = remember(sample) { sampleWords(sample) }
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TagColors.Black).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        words.forEach { w ->
            val on = w in picks
            Text(
                w,
                Modifier.clip(RoundedCornerShape(8.dp)).background(if (on) TagColors.Lime else TagColors.Black)
                    .clickable { onPicked(words, if (on) picks - w else if (picks.size < 5) picks + w else picks) }
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 14.sp, color = if (on) TagColors.OnLime else TagColors.White)
            )
        }
    }
}

/** A step's number in a circle; hollow and empty until it has one. */
@Composable
private fun StepDot(number: Int?) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(if (number != null) TagColors.Lime else androidx.compose.ui.graphics.Color.Transparent)
            .border(2.dp, if (number != null) TagColors.Lime else TagColors.Outline, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (number != null) Text("$number", style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = TagColors.OnLime))
    }
}

/** Two-page sequence rule builder: select ordered samples, then configure stages. */
@Composable
private fun SequenceBuilderPage(pkg: String, label: String, existing: UserRule?, onDone: () -> Unit) {
    val context = LocalContext.current
    val book = remember { UserRules.book(context) }
    val logged = remember { NotificationSamples.history(pkg, 20).reversed() } // oldest first, the order things happened
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var iconMode by remember { mutableStateOf(existing?.iconMode?.takeIf { it != UserRule.IconMode.NONE } ?: UserRule.IconMode.APP) }
    val stages = remember { mutableStateListOf<StageDraft>().also { l -> existing?.stages?.forEach { l.add(StageDraft(it.label, it.regex, it.icon)) } } }
    var picking by remember { mutableStateOf(existing == null && logged.isNotEmpty()) }
    var open by remember { mutableStateOf<Int?>(null) }
    var pattern by remember { mutableStateOf(false) }
    var testOpen by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    var deleteArmed by remember { mutableStateOf(false) }
    val back: () -> Unit = {
        when {
            picking && existing != null -> picking = false
            !picking && existing == null && logged.isNotEmpty() -> picking = true
            else -> onDone()
        }
    }
    BackHandler(onBack = back)

    fun next() {
        val sampled = stages.indices.filter { stages[it].auto && stages[it].sample != null }
        val guesses = Sequence.phrases(sampled.map { stages[it].sample!!.let { s -> s.title to s.text } })
        sampled.forEachIndexed { k, i -> stages[i] = stages[i].copy(regex = guesses[k]) }
        open = stages.indexOfFirst { it.regex.isBlank() }.takeIf { it >= 0 }
        picking = false
    }

    fun draft(): UserRule {
        val st = stages.map { SeqStage(it.label.trim(), it.regex.trim(), it.icon) }
        return UserRule(
            id = existing?.id ?: java.util.UUID.randomUUID().toString().take(8), pkg = pkg, appLabel = label, name = name.trim(),
            regex = if (st.isEmpty()) "" else Sequence.combined(st), pill = st.firstOrNull()?.label?.ifBlank { "Stage" } ?: "Stage",
            field = UserRule.Field.BOTH, timeoutSeconds = 0, ignoreCase = true, iconMode = iconMode,
            iconName = existing?.iconName ?: "ic_capsule_bolt", pillMode = UserRule.PillMode.EXACT, enabled = existing?.enabled ?: true,
            createdAt = existing?.createdAt ?: System.currentTimeMillis(), stages = st
        )
    }

    @Composable
    fun Title() {
        FormGap(12)
        Row(verticalAlignment = Alignment.CenterVertically) {
            RuleAppGlyph(pkg, 44)
            FormGapW(12)
            Column { ScreenTitleSmall(label); Text("sequence", style = FormMono) }
        }
    }
    val bold = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White)
    val small = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, color = TagColors.Outline)

    if (picking) {
        SubScreen(
            back, spacing = 8.dp,
            action = {
                FloatingButton(
                    filled = true, modifier = Modifier.alpha(if (stages.size >= Sequence.MIN_STAGES) 1f else 0.4f),
                    onClick = { if (stages.size >= Sequence.MIN_STAGES) next() }
                ) { tint -> TagIcon(R.drawable.ic_arrow_forward, tint, size = 26.dp) }
            }
        ) {
            Title()
            FormCaption("Tap each step, first one first.")
            logged.forEach { smp ->
                val at = stages.indexOfFirst { it.sample?.title == smp.title && it.sample.text == smp.text }
                FormPlate(onClick = {
                    if (at >= 0) stages.removeAt(at)
                    else if (stages.size < Sequence.MAX_STAGES) stages.add(
                        StageDraft(Sequence.labelOf(smp.title, smp.text), Sequence.phrase(smp.title, smp.text), "", AiRuleHelper.Sample(smp.title, smp.text, smp.shape), auto = true)
                    )
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StepDot(if (at >= 0) at + 1 else null)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(smp.title.ifBlank { "(no title)" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = bold)
                            if (smp.text.isNotBlank()) Text(smp.text, maxLines = 2, overflow = TextOverflow.Ellipsis, style = small)
                        }
                    }
                }
            }
            FormButton("Add a step by hand", { if (stages.size < Sequence.MAX_STAGES) { stages.add(StageDraft("", "")); next() } }, filled = false)
        }
        return
    }

    val problem = remember(stages.toList(), name) { if (stages.isEmpty()) null else book.validate(draft()) }

    // Replay logged notifications oldest-first to preview final stage.
    val rx = stages.map { SafeRegex.compile(it.regex, true).getOrNull() }
    var run = Sequence.State.NONE
    var clock = 0L
    var last: Sequence.Update? = null
    val lines = logged.map { s ->
        clock += 60_000L
        val body = "${s.title} ${s.text}".trim()
        val r = Sequence.advance(stages.size, run, clock, { k -> rx[k]?.let { SafeRegex.find(it, body) is SafeRegex.Outcome.Found } == true }, body)
        if (r != null) { run = r.second; last = r.first }
        (r?.first?.let { "${it.filled}/${it.total} · ${stages[it.stage].label.ifBlank { "…" }}" } ?: "—") to s.title.ifBlank { s.text }
    }
    val moves = lines.filter { it.first != "—" }

    SubScreen(
        back, spacing = 10.dp,
        header = {
            SeqPreview(
                pkg, last?.let { stages.getOrNull(it.stage)?.label?.ifBlank { null } } ?: stages.firstOrNull()?.label?.ifBlank { null },
                last?.filled ?: if (stages.isEmpty()) 0 else 1, stages.size
            )
        },
        action = {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (existing != null) {
                    FloatingButton(
                        filled = deleteArmed, accent = if (deleteArmed) TagColors.Signal else TagColors.Lime,
                        onAccent = if (deleteArmed) TagColors.OnSignal else TagColors.White,
                        onClick = { if (deleteArmed) { book.delete(existing.id); onDone() } else deleteArmed = true }
                    ) { tint -> TagIcon(R.drawable.ic_trash, tint, size = 26.dp) }
                }
                val ready = stages.size >= Sequence.MIN_STAGES && problem == null
                FloatingButton(
                    filled = true, modifier = Modifier.alpha(if (ready) 1f else 0.4f),
                    onClick = { if (ready) { note = book.upsert(draft()); if (note == null) onDone() } }
                ) { tint -> TagIcon(R.drawable.ic_check, tint, size = 26.dp) }
            }
        }
    ) {
        Title()
        FormField(name, { name = it }, "A name, like “Food order”")
        FormGap(4)

        // The steps, joined by a line. One is open at a time.
        Column {
            stages.forEachIndexed { i, st ->
                if (i > 0) Box(Modifier.padding(start = 32.dp).width(2.dp).height(10.dp).background(TagColors.Lime))
                val isOpen = open == i
                FormPlate {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            Modifier.fillMaxWidth().clickable { open = if (isOpen) null else i; pattern = false },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StepDot(i + 1)
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(st.label.ifBlank { "Step ${i + 1}" }, maxLines = 1, overflow = TextOverflow.Ellipsis, style = bold)
                                Text(
                                    Sequence.friendly(st.regex).ifBlank { "Looks for nothing yet" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    style = small.copy(color = if (st.regex.isBlank()) TagColors.Signal else TagColors.Outline)
                                )
                            }
                            TagIcon(R.drawable.ic_chevron_right, TagColors.Lime, Modifier.rotate(if (isOpen) 90f else 0f), 20.dp)
                        }
                        Reveal(isOpen) {
                            androidx.compose.runtime.CompositionLocalProvider(LocalFormWell provides true) {
                                FormField(st.label, { stages[i] = st.copy(label = it) }, "Name on the chip")
                                if (st.sample != null) {
                                    SentenceWords(st.sample, st.picks) { words, now ->
                                        val made = Sequence.pattern(words, now)
                                        stages[i] = st.copy(picks = now, regex = made, auto = false, label = st.label.ifBlank { now.joinToString(" ").take(22) })
                                    }
                                }
                                if (st.sample == null || pattern) FormField(st.regex, { stages[i] = st.copy(regex = it, auto = false) }, "Words to look for", mono = true)
                                StageIconField(st.label.ifBlank { label }, pkg, st.sample, st.icon) { stages[i] = stages[i].copy(icon = it) }
                            }
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                if (st.sample != null) TextAction(if (pattern) "HIDE PATTERN" else "PATTERN") { pattern = !pattern }
                                Spacer(Modifier.weight(1f))
                                if (i > 0) TextAction("UP") { val t = stages.removeAt(i); stages.add(i - 1, t); open = i - 1 }
                                if (i < stages.lastIndex) TextAction("DOWN") { val t = stages.removeAt(i); stages.add(i + 1, t); open = i + 1 }
                                TextAction("REMOVE", TagColors.Signal) { open = null; stages.removeAt(i) }
                            }
                        }
                    }
                }
            }
        }
        FormButton(if (logged.isEmpty()) "Add a step" else "Add steps", {
            if (logged.isNotEmpty()) picking = true
            else if (stages.size < Sequence.MAX_STAGES) { stages.add(StageDraft("", "")); open = stages.lastIndex }
        }, filled = false)

        problem?.let { FormNotice(it) }
        note?.let { FormNotice(it) }

        if (lines.isNotEmpty() && stages.isNotEmpty()) Collapsible("Test run", testOpen, { testOpen = !testOpen }) {
            moves.forEach { (res, src) ->
                Column(Modifier.padding(horizontal = 10.dp)) {
                    Text(res, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FormMono.copy(color = TagColors.White))
                    Text(src.take(60), maxLines = 1, overflow = TextOverflow.Ellipsis, style = FormMono)
                }
            }
            if (moves.isEmpty()) FormCaption("Nothing logged moves it yet.")
            else if (lines.size > moves.size) Text("${lines.size - moves.size} others did not match.", Modifier.padding(horizontal = 10.dp), style = FormMono)
        }

        FormLabel("Icon")
        val icons = listOf(UserRule.IconMode.APP, UserRule.IconMode.BUILTIN)
        TagSegments(listOf("App’s icon", "TAG’s bolt"), icons.indexOf(iconMode).coerceAtLeast(0), { iconMode = icons[it] })
        if (deleteArmed) FormCaption("Tap the bin again to delete this sequence.", color = TagColors.Dim)
        FormGap(24)
    }
}
