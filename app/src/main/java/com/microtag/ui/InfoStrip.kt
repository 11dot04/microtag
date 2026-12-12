package com.microtag.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The divider between the main screen's numeral and the tiles, for palettes that have a highlight colour (Graphite's
 * orange). Graphite's oddity: the strip is a product label. Everything it could say is already on the numeral, so it
 * says nothing useful, quietly: a line of regulatory-style text and a small conformity-style glyph on the right.
 * Static on purpose; no scrolling.
 */
@Composable
fun InfoStrip(modifier: Modifier = Modifier) {
    val colour = TagColors.Highlight ?: return
    val ink = TagColors.Black
    val label = TextStyle(
        fontFamily = TagFonts.data, fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 1.sp, color = ink
    )
    Row(
        modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(colour)
            // A graduated edge along the foot, like the rule of an instrument: a tick every 6dp, every fifth one longer.
            .drawBehind {
                val step = 6.dp.toPx()
                val w = 1.dp.toPx()
                var i = 0
                var x = 20.dp.toPx()
                while (x <= size.width - 20.dp.toPx()) {
                    val len = (if (i % 5 == 0) 6.dp else 3.dp).toPx()
                    drawLine(ink.copy(alpha = 0.55f), Offset(x, size.height), Offset(x, size.height - len), w)
                    x += step
                    i++
                }
            }
            .padding(horizontal = 20.dp)
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The revision, inverted like a label stuck on a casing.
        Text(
            "REV 11.04",
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.clip(RoundedCornerShape(3.dp)).background(ink).padding(horizontal = 7.dp, vertical = 3.dp),
            style = label.copy(color = colour)
        )
        Spacer(Modifier.width(10.dp))
        // Takes the room that is left and clips, so a narrow screen can never push it into the mark.
        Text(
            "USER-SERVICEABLE PARTS INSIDE",
            modifier = Modifier.weight(1f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            style = label
        )
        Spacer(Modifier.width(10.dp))
        // The maker's mark, stamped where a regulatory mark would go. (Not a CE mark: that is a legal declaration, and this isn't one.)
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.microtag.R.drawable.ic_tag_wordmark),
            contentDescription = null,
            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(ink),
            modifier = Modifier.height(11.dp).aspectRatio(778f / 293f)
        )
    }
}
