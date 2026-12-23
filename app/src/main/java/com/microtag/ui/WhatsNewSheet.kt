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
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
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
 * What changed since the last version the person saw. The sheet's top corner (on the side of the hand that holds the
 * phone) is cut away, and two round buttons hang in the cut: the release page on GitHub, and a tick that closes it. The
 * title sits in the room the cut leaves beside them, and the list scrolls underneath.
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
        val notchH = button + pad          // the buttons hang from the card's top edge, with a gap beneath them
        val narrow = LocalConfiguration.current.screenWidthDp < 360
        val shape = remember(right) { CornerNotchShape(right, 32.dp, button, pad) }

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
                        Column(Modifier.padding(horizontal = 24.dp)) {
                            Box(Modifier.fillMaxWidth().height(notchH), contentAlignment = if (right) Alignment.CenterStart else Alignment.CenterEnd) {
                                // The word is "diff", in Montserrat Medium drawn as an outline, like the GitHub button beside it.
                                val size = if (narrow) 46.sp else 62.sp
                                Text(
                                    "D!FF",
                                    style = TextStyle(
                                        fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = size, lineHeight = size,
                                        color = TagColors.White, drawStyle = Stroke(width = 3f, join = StrokeJoin.Round)
                                    ),
                                    modifier = Modifier.semantics { contentDescription = "What's new" }
                                )
                            }
                            Box(Modifier.weight(1f, fill = false)) {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(top = 22.dp, bottom = 30.dp)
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
                    // The two buttons live in the cut-away corner, outside the card; the outer one is flush with the card's edge.
                    Row(
                        Modifier.align(if (right) Alignment.TopEnd else Alignment.TopStart),
                        horizontalArrangement = Arrangement.spacedBy(pad)
                    ) {
                        RoundButton(button, filled = false, accent = true, onClick = {
                            val url = "https://github.com/11dot04/microtag/releases/tag/v$current"
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }) { TagIcon(R.drawable.ic_github, TagColors.Lime, size = 26.dp) }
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
private fun RoundButton(size: Dp, filled: Boolean, onClick: () -> Unit, accent: Boolean = false, content: @Composable () -> Unit) {
    Box(
        Modifier.size(size).clip(CircleShape)
            .then(if (filled) Modifier.background(TagColors.Lime) else Modifier.border(2.dp, if (accent) TagColors.Lime else TagColors.Outline, CircleShape).background(TagColors.Black))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * A rounded card with one top corner cut away around two round buttons that hang from its top edge. Drawn here for the
 * right-hand version, upside down: a flat floor runs in from the right edge under both buttons, curves round the near
 * one on an arc concentric with it ([gap] outside the button), and climbs away on a 60° slant, tangent to that arc, to
 * the top edge. The outer button is flush with the card's right edge. Every other corner is softened. [right] picks the
 * corner; the left one is the mirror image.
 */
private class CornerNotchShape(
    private val right: Boolean, private val radius: Dp, private val button: Dp, private val gap: Dp
) : Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val r = with(density) { radius.toPx() }
        val d = with(density) { button.toPx() }
        val g = with(density) { gap.toPx() }
        val arcR = d / 2f + g                      // concentric with the near button
        val cx = w - d - g - d / 2f                // centre of the near button; the far one sits at its right, flush with the edge
        val cy = h - d / 2f                        // built with the buttons standing on the bottom; flipped at the end
        val roofY = cy - arcR
        val tx = cx - arcR * kotlin.math.cos(Math.toRadians(30.0)).toFloat()   // where the slant leaves the arc, at 210°
        val ty = cy - arcR * 0.5f
        val ax = tx - (h - ty) / kotlin.math.sqrt(3f)                          // where the slant (60° from flat) meets the edge
        val ri = r                                    // the corner under the tick, like the other outer corners
        val ka = with(density) { 20.dp.toPx() }       // where the slant meets the top edge
        val rt = r                                    // the free top corner

        val path = Path()
        // Rounds the corner at (px, py) between the points before and after it.
        fun corner(px: Float, py: Float, bx: Float, by: Float, nx: Float, ny: Float, rad: Float, first: Boolean) {
            val l1 = kotlin.math.hypot(bx - px, by - py)
            val l2 = kotlin.math.hypot(nx - px, ny - py)
            val kk = minOf(rad, l1 / 2f, l2 / 2f)
            val sx = px + (bx - px) / l1 * kk
            val sy = py + (by - py) / l1 * kk
            if (first) path.moveTo(sx, sy) else path.lineTo(sx, sy)
            path.quadraticBezierTo(px, py, px + (nx - px) / l2 * kk, py + (ny - py) / l2 * kk)
        }
        corner(0f, 0f, 0f, h, w, 0f, r, first = true)
        corner(w, 0f, 0f, 0f, w, roofY, r, first = false)
        corner(w, roofY, w, 0f, cx, roofY, ri, first = false)
        path.lineTo(cx, roofY)
        // Round the near button, from its top round to the up-left point (anticlockwise on screen).
        path.arcTo(androidx.compose.ui.geometry.Rect(cx - arcR, cy - arcR, cx + arcR, cy + arcR), 270f, -60f, false)
        corner(ax, h, tx, ty, 0f, h, ka, first = false)
        corner(0f, h, ax, h, 0f, 0f, rt, first = false)
        path.close()
        // Turn it over (the cut hangs from the top) and, for the left hand, mirror it.
        path.transform(Matrix().apply { translate(if (right) 0f else w, h); scale(if (right) 1f else -1f, -1f) })
        return Outline.Generic(path)
    }
}
