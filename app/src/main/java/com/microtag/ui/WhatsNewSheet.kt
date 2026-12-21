package com.microtag.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.microtag.R
import com.microtag.inspect.sans
import com.microtag.update.WhatsNew
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The "what's new" text for the first launch after an update, or null when there is nothing to show. */
fun whatsNewFor(context: Context, settings: TagSettings): List<WhatsNew.Section>? {
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull() ?: return null
    val current = info.versionName ?: return null
    val seen = settings.seenVersion
    if (seen == current) return null
    // A fresh install has nothing to catch up on: remember the version and stay quiet.
    if (seen == null && info.firstInstallTime == info.lastUpdateTime) { settings.seenVersion = current; return null }
    val text = runCatching { context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }.getOrNull()
    val sections = text?.let { WhatsNew.between(WhatsNew.parse(it), seen, current) }.orEmpty()
    if (sections.isEmpty()) { settings.seenVersion = current; return null }
    return sections
}

/** The newest few sections, whatever was seen: for the debug build's preview button. */
fun previewSections(context: Context): List<WhatsNew.Section> {
    val text = runCatching { context.assets.open("CHANGELOG.md").bufferedReader().use { it.readText() } }.getOrNull() ?: return emptyList()
    return WhatsNew.parse(text).filter { it.items.isNotEmpty() }.take(3)
}

/**
 * What changed since the last version the person saw. The sheet's bottom corner (on the side of the hand that holds the
 * phone) is cut away, and two round buttons sit in the cut: the release page on GitHub, and a tick that closes it.
 */
@Composable
fun WhatsNewSheet(settings: TagSettings, sections: List<WhatsNew.Section>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val current = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    val right = settings.rightHanded

    fun close() {
        if (!shown) return
        shown = false
        settings.seenVersion = current
        scope.launch { delay(230); onDismiss() }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f); window?.isNavigationBarContrastEnforced = false }
        val noRipple = remember { MutableInteractionSource() }
        val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.8f
        val button = 54.dp
        val pad = 10.dp
        val notchW = button * 2 + pad * 3
        val notchH = button + pad * 2
        val shape = remember(right) { CornerNotchShape(right, 32.dp, notchW, notchH) }

        Box(
            Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f))
                .clickable(interactionSource = noRipple, indication = null) { close() }
        ) {
            AnimatedVisibility(
                visible = shown,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(TagMotion.spatial()) { it },
                exit = slideOutVertically(TagMotion.fastEffects()) { it }
            ) {
                Box(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).navigationBarsPadding().padding(bottom = 8.dp)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                ) {
                    Box(
                        Modifier.fillMaxWidth().heightIn(max = maxHeight)
                            .clip(shape).background(TagColors.Black).border(2.dp, TagColors.Outline, shape)
                    ) {
                        Column(Modifier.padding(horizontal = 24.dp).padding(top = 26.dp)) {
                            TagLabel("What's new", "in $current", TagColors.White, size = 30.sp)
                            Spacer(Modifier.height(14.dp))
                            Box(Modifier.weight(1f, fill = false)) {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(top = 10.dp, bottom = notchH + 24.dp)
                                ) {
                                    sections.forEachIndexed { i, sec ->
                                        if (sections.size > 1) item(key = "h${sec.version}") {
                                            Text(if (sec.version == "next") "COMING NEXT" else "VERSION ${sec.version}", style = sans(11f, FontWeight.Bold, TagColors.Lime, 1.8f), modifier = Modifier.padding(top = if (i == 0) 0.dp else 10.dp))
                                        }
                                        items(sec.items, key = { "${sec.version}/${it.title}/${it.body.hashCode()}" }) { it -> Entry(it) }
                                    }
                                }
                                SheetFade(Modifier.align(Alignment.TopCenter), top = true)
                                SheetFade(Modifier.align(Alignment.BottomCenter), top = false)
                            }
                        }
                    }
                    // The two buttons live in the cut-away corner, outside the card.
                    Row(
                        Modifier.align(if (right) Alignment.BottomEnd else Alignment.BottomStart).padding(pad),
                        horizontalArrangement = Arrangement.spacedBy(pad)
                    ) {
                        RoundButton(button, filled = false, onClick = {
                            val url = "https://github.com/11dot04/microtag/releases/tag/v$current"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { TagIcon(R.drawable.ic_github, TagColors.White, size = 26.dp) }
                        RoundButton(button, filled = true, onClick = ::close) { TagIcon(R.drawable.ic_check, TagColors.OnLime, size = 26.dp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Entry(item: WhatsNew.Item) {
    Column {
        if (item.title.isNotEmpty()) Text(item.title, style = sans(15f, FontWeight.Bold, TagColors.White))
        if (item.body.isNotEmpty()) Text(
            item.body, style = sans(13f, FontWeight.Medium, TagColors.White.copy(alpha = 0.72f)).copy(lineHeight = 19.sp),
            modifier = Modifier.padding(top = if (item.title.isEmpty()) 0.dp else 3.dp)
        )
    }
}

@Composable
private fun RoundButton(size: Dp, filled: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .then(if (filled) Modifier.background(TagColors.Lime) else Modifier.border(2.dp, TagColors.Outline, CircleShape).background(TagColors.Black))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * A rounded card with one bottom corner cut away as a rectangle ([notchW] x [notchH]), every corner softened: the outer
 * ones with [radius], the edges of the cut with a smaller one. [right] picks the corner.
 */
private class CornerNotchShape(
    private val right: Boolean, private val radius: Dp, private val notchW: Dp, private val notchH: Dp
) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val r = with(density) { radius.toPx() }
        val nw = with(density) { notchW.toPx() }.coerceAtMost(w / 2f)
        val nh = with(density) { notchH.toPx() }.coerceAtMost(h / 2f)
        val ri = with(density) { 18.dp.toPx() }
        // Corners clockwise from the top left, for the notch at the bottom right; the left-hand version mirrors x.
        val pts = listOf(
            Offset(0f, 0f) to r, Offset(w, 0f) to r, Offset(w, h - nh) to ri,
            Offset(w - nw, h - nh) to ri, Offset(w - nw, h) to ri, Offset(0f, h) to r
        ).map { (o, rad) -> Offset(if (right) o.x else w - o.x, o.y) to rad }
        val path = Path()
        val n = pts.size
        for (i in 0 until n) {
            val (p, rad) = pts[i]
            val prev = pts[(i + n - 1) % n].first
            val next = pts[(i + 1) % n].first
            val l1 = kotlin.math.hypot(prev.x - p.x, prev.y - p.y)
            val l2 = kotlin.math.hypot(next.x - p.x, next.y - p.y)
            val k = minOf(rad, l1 / 2f, l2 / 2f)
            val a = Offset(p.x + (prev.x - p.x) / l1 * k, p.y + (prev.y - p.y) / l1 * k)
            val b = Offset(p.x + (next.x - p.x) / l2 * k, p.y + (next.y - p.y) / l2 * k)
            if (i == 0) path.moveTo(a.x, a.y) else path.lineTo(a.x, a.y)
            path.quadraticBezierTo(p.x, p.y, b.x, b.y)
        }
        path.close()
        return Outline.Generic(path)
    }
}
