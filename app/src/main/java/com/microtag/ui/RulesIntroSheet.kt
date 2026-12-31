package com.microtag.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.microtag.inspect.sans
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Spotlight overlay connected to the Rules split button.
 * When [allThree] is false, highlights the trailing dropdown half and explains Ongoing and Sequence.
 * When [allThree] is true, highlights both halves and explains all three rule types.
 */
@Composable
fun RulesIntroSheet(
    whole: Rect,
    leading: Rect,
    trailing: Rect,
    allThree: Boolean,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(false) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(Unit) { shown = true }

    val alpha by animateFloatAsState(if (shown) 1f else 0f, TagMotion.fastEffects(), label = "rules-intro")

    fun close() {
        if (!shown) return
        shown = false
        scope.launch { delay(180); onDismiss() }
    }

    Dialog(
        onDismissRequest = ::close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.isNavigationBarContrastEnforced = false
        }

        val padPx = with(density) { 3.dp.toPx() }
        val innerPx = with(density) { 4.dp.toPx() }
        val strokePx = with(density) { 2.dp.toPx() }
        val stemPx = with(density) { 22.dp.toPx() }
        val cardRadius = 24.dp

        val localWhole = whole.translate(-origin)
        val localLeading = leading.translate(-origin)
        val localTrailing = trailing.translate(-origin)
        val outerRect = localWhole.inflate(padPx)
        val cardTopPx = outerRect.bottom + stemPx
        val stemX = if (allThree) localWhole.center.x else localTrailing.center.x

        val noRipple = remember { MutableInteractionSource() }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin = it.positionInWindow() }
                .graphicsLayer { this.alpha = alpha }
                .clickable(interactionSource = noRipple, indication = null) { close() }
        ) {
            // Dimmed scrim with exact split-button cutout and connected white outline.
            Canvas(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            ) {
                drawRect(Color.Black.copy(alpha = 0.72f))

                if (localWhole.width > 0f && localWhole.height > 0f) {
                    val outerLead = CornerRadius(localLeading.height / 2f)
                    val innerCorner = CornerRadius(innerPx)
                    val leadPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = localLeading,
                                topLeft = outerLead,
                                bottomLeft = outerLead,
                                topRight = innerCorner,
                                bottomRight = innerCorner
                            )
                        )
                    }
                    val trailPath = Path().apply {
                        addRoundRect(
                            RoundRect(
                                rect = localTrailing,
                                topLeft = innerCorner,
                                bottomLeft = innerCorner,
                                topRight = outerLead,
                                bottomRight = outerLead
                            )
                        )
                    }
                    drawPath(leadPath, Color.Black, blendMode = BlendMode.Clear)
                    drawPath(trailPath, Color.Black, blendMode = BlendMode.Clear)

                    // On the v2 intro, keep the existing "New rule" half softly dimmed.
                    if (!allThree) {
                        drawPath(leadPath, Color.Black.copy(alpha = 0.52f))
                    }

                    val outlinePath = Path().apply {
                        addRoundRect(RoundRect(outerRect, CornerRadius(outerRect.height / 2f)))
                    }
                    drawPath(outlinePath, Color.White, style = Stroke(width = strokePx))
                    drawLine(
                        color = Color.White,
                        start = Offset(stemX, outerRect.bottom),
                        end = Offset(stemX, cardTopPx + strokePx),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Connected callout card directly beneath the split button.
            if (localWhole.width > 0f && localWhole.height > 0f) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .offset { IntOffset(0, cardTopPx.roundToInt()) }
                        .padding(horizontal = 20.dp)
                        .clip(RoundedCornerShape(cardRadius))
                        .background(TagColors.Black)
                        .border(2.dp, TagColors.White, RoundedCornerShape(cardRadius))
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        if (allThree) "RULE TYPES" else "TWO NEW KINDS",
                        style = sans(11f, FontWeight.Bold, TagColors.Lime, 1.8f)
                    )
                    if (allThree) {
                        RuleKindItem(
                            "Rule",
                            "Matches a notification once and turns it into a chip."
                        )
                    }
                    RuleKindItem(
                        "Ongoing",
                        "Follows one persistent notification, like a timer, download or ride, and updates its chip as long as it stays."
                    )
                    RuleKindItem(
                        "Sequence",
                        "Turns an app's run of notifications, like an order from placed to delivered, into one progress chip."
                    )
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.weight(1f))
                        FormButton("Got it", ::close)
                    }
                }
            }
        }
    }
}

@Composable
private fun RuleKindItem(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = sans(15f, FontWeight.Bold, TagColors.White))
        Text(
            body,
            style = sans(13f, FontWeight.Medium, TagColors.White.copy(alpha = 0.72f)).copy(lineHeight = 19.sp)
        )
    }
}
