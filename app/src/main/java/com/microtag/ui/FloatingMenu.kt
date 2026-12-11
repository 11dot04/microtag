package com.microtag.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.microtag.R

private val BUTTON = 60.dp
private val OPEN_HEIGHT = 136.dp

/**
 * The dashboard's two floating buttons, on the side of the hand that holds the phone. Closed: Settings above, Menu below.
 * Open: the settings circle grows into a capsule holding Stats and Logs, and the two menu bars cross into a close mark.
 */
@Composable
fun FloatingMenu(onSettings: () -> Unit, onStats: () -> Unit, onLogs: () -> Unit, onSearch: () -> Unit = {}) {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    val p by animateFloatAsState(if (open) 1f else 0f, TagMotion.spatial(), label = "menu")
    val t = p.coerceIn(0f, 1f)
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BackHandler(enabled = open) { open = false }

    Box(Modifier.fillMaxSize()) {
        // A tap anywhere else closes the menu.
        if (open) Box(
            Modifier.fillMaxSize().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { open = false }
        )
        // The search pill: frosted glass over the blurred foot, level with the menu button, spanning to the far edge.
        val pill = RoundedCornerShape(BUTTON / 2)
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = if (TagHand.right) 20.dp else 92.dp, end = if (TagHand.right) 92.dp else 20.dp)
                .padding(bottom = bottom + 16.dp)
                .height(BUTTON)
                .clip(pill)
                // Glass: lighter at the top where it catches the light, a bright rim fading round the edge, and a thin inner glow.
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.08f))))
                .border(1.dp, androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.08f), Color.White.copy(alpha = 0.22f))), pill)
                .drawBehind {
                    val inset = 1.5.dp.toPx()
                    drawRoundRect(
                        androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent), endY = size.height * 0.45f),
                        topLeft = Offset(inset, inset), size = androidx.compose.ui.geometry.Size(size.width - 2 * inset, size.height - 2 * inset),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2 - inset),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
                    )
                }
                .clickable { view.tick(Tick.Press); open = false; onSearch() }
                .semantics { contentDescription = "Search" }
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TagIcon(R.drawable.ic_search, TagColors.White.copy(alpha = 0.85f), size = 22.dp)
            Text("Search", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = TagColors.White.copy(alpha = 0.75f)))
        }
        Column(
            Modifier.align(TagHand.major).padding(horizontal = 20.dp).padding(bottom = bottom + 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // One container: a circle when closed, a capsule when open.
            val shape = RoundedCornerShape(BUTTON / 2)
            Box(
                Modifier
                    .width(BUTTON)
                    .height(BUTTON + (OPEN_HEIGHT - BUTTON) * p.coerceAtLeast(0f))
                    .shadow(12.dp, shape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(shape)
                    .background(TagColors.Black)
                    .border(3.dp, TagColors.Lime, shape)
            ) {
                if (t < 0.5f) Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = 1f - t * 2f }
                        .clickable { view.tick(Tick.Press); onSettings() }
                        .semantics { contentDescription = "Settings" },
                    contentAlignment = Alignment.Center
                ) { TagIcon(R.drawable.ic_settings, TagColors.Lime, size = 30.dp) }
                else Column(
                    Modifier.fillMaxSize().graphicsLayer { alpha = t * 2f - 1f },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier.width(BUTTON).weight(1f)
                            .clickable { view.tick(Tick.Press); open = false; onStats() }
                            .semantics { contentDescription = "Stats" },
                        contentAlignment = Alignment.Center
                    ) { TagIcon(R.drawable.ic_menu_stats, TagColors.Lime, size = 28.dp) }
                    Box(
                        Modifier.width(BUTTON).weight(1f)
                            .clickable { view.tick(Tick.Press); open = false; onLogs() }
                            .semantics { contentDescription = "Logs" },
                        contentAlignment = Alignment.Center
                    ) { TagIcon(R.drawable.ic_menu_logs, TagColors.Lime, size = 28.dp) }
                }
            }
            val bar = TagColors.OnLime
            Box(
                Modifier
                    .size(BUTTON)
                    .shadow(12.dp, CircleShape, ambientColor = Color.Black, spotColor = Color.Black)
                    .clip(CircleShape)
                    .background(TagColors.Lime)
                    .clickable { view.tick(Tick.Press); open = !open }
                    .semantics { contentDescription = if (open) "Close menu" else "Menu" },
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(26.dp).graphicsLayer { rotationZ = 180f * p }) {
                    // Two bars: apart and level when closed, together and crossed when open.
                    val half = size.width / 2f
                    val gap = 4.5.dp.toPx() * (1f - t)
                    val angle = Math.toRadians(45.0 * t)
                    val dx = (half * kotlin.math.cos(angle)).toFloat()
                    val dy = (half * kotlin.math.sin(angle)).toFloat()
                    val stroke = 2.4.dp.toPx()
                    drawLine(bar, Offset(center.x - dx, center.y - gap - dy), Offset(center.x + dx, center.y - gap + dy), stroke, StrokeCap.Round)
                    drawLine(bar, Offset(center.x - dx, center.y + gap + dy), Offset(center.x + dx, center.y + gap - dy), stroke, StrokeCap.Round)
                }
            }
        }
    }
}
