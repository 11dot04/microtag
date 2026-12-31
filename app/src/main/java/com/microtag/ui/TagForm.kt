package com.microtag.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Shared form primitives built from the active palette. */

/** True when inside a plate container so nested fields use the sunken well background. */
val LocalFormWell = androidx.compose.runtime.compositionLocalOf { false }

@Composable
fun FormTitle(text: String) {
    FitText(
        AnnotatedString(text),
        TextStyle(
            fontFamily = TagFonts.display, fontWeight = FontWeight.Black, fontSize = 56.sp, lineHeightStyle = TagLines, lineHeight = 60.sp,
            letterSpacing = (-1.5).sp, color = TagColors.White, fontSynthesis = TagFonts.NoSynthesis
        ),
        Modifier.fillMaxWidth()
    )
}

@Composable
fun FormCaption(text: String, modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color = TagColors.Outline) {
    Text(text, modifier, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, lineHeightStyle = TagLines, lineHeight = 21.sp, color = color))
}

@Composable
fun FormLabel(text: String) {
    Text(
        text.uppercase(), modifier = Modifier.padding(top = 14.dp, start = 4.dp),
        style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = TagColors.Outline)
    )
}

/** A sentence about what went wrong, on the warning colour. */
@Composable
fun FormNotice(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(TagColors.Signal).padding(horizontal = 18.dp, vertical = 12.dp),
        style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeightStyle = TagLines, lineHeight = 19.sp, color = TagColors.OnSignal)
    )
}

@Composable
fun FormPlate(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val view = LocalView.current
    Box(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(if (LocalFormWell.current) TagColors.Black else TagColors.Surface)
            .then(if (onClick != null) Modifier.clickable { view.tick(Tick.Press); onClick() } else Modifier)
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) { content() }
}

@Composable
fun FormField(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier,
    mono: Boolean = false, singleLine: Boolean = true, secret: Boolean = false, number: Boolean = false, minHeight: Int = 48
) {
    val ink = TagColors.White
    BasicTextField(
        value = value, onValueChange = onChange, singleLine = singleLine,
        textStyle = TextStyle(fontFamily = if (mono) TagFonts.data else Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = ink),
        cursorBrush = SolidColor(TagColors.Lime),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
        modifier = modifier.fillMaxWidth(),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = minHeight.dp).clip(RoundedCornerShape(18.dp)).background(if (LocalFormWell.current) TagColors.Black else TagColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
            ) {
                if (value.isEmpty()) Text(hint, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = TagColors.Dim))
                inner()
            }
        }
    )
}

/** A pill button. Filled is the main action; outlined is everything else. */
@Composable
fun FormButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, enabled: Boolean = true, danger: Boolean = false) {
    val view = LocalView.current
    val bg = if (!filled) androidx.compose.ui.graphics.Color.Transparent else if (danger) TagColors.Signal else TagColors.Lime
    val fg = if (!filled) (if (danger) TagColors.Signal else TagColors.White) else if (danger) TagColors.OnSignal else TagColors.OnLime
    Box(
        modifier.heightIn(min = 46.dp).clip(CircleShape).background(bg)
            .border(2.dp, if (filled) bg else if (danger) TagColors.Signal else TagColors.Outline, CircleShape)
            .then(if (enabled) Modifier.clickable { view.tick(Tick.Press); onClick() } else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        // One line, always: a long word in a narrow button shrinks instead of breaking.
        FitText(AnnotatedString(label), TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = fg.copy(alpha = if (enabled) 1f else 0.4f)), minSize = 9.sp, contentAlignment = Alignment.Center)
    }
}

/** A filled button that is only an icon, for an action that sits in a row with worded ones. [label] is read out. */
@Composable
fun FormIconButton(icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Box(
        modifier.heightIn(min = 46.dp).width(64.dp).clip(CircleShape).background(TagColors.Lime)
            .clickable(onClickLabel = label) { view.tick(Tick.Press); onClick() }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { TagIcon(icon, TagColors.OnLime, size = 22.dp) }
}

/** Material 3 Expressive split button: the main action, and an arrow part that opens a short menu of related ones. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FormSplitButton(
    label: String,
    onClick: () -> Unit,
    options: List<Pair<String, () -> Unit>>,
    modifier: Modifier = Modifier,
    onBounds: ((whole: Rect, leading: Rect, trailing: Rect) -> Unit)? = null
) {
    val view = LocalView.current
    var open by remember { mutableStateOf(false) }
    var wholeRect by remember { mutableStateOf(Rect.Zero) }
    var leadingRect by remember { mutableStateOf(Rect.Zero) }
    var trailingRect by remember { mutableStateOf(Rect.Zero) }
    fun report() {
        if (onBounds != null && wholeRect != Rect.Zero && leadingRect != Rect.Zero && trailingRect != Rect.Zero) {
            onBounds(wholeRect, leadingRect, trailingRect)
        }
    }
    val colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = TagColors.Lime, contentColor = TagColors.OnLime)
    Box(modifier) {
        androidx.compose.material3.SplitButtonLayout(
            modifier = Modifier.onGloballyPositioned {
                val r = it.boundsInWindow()
                if (r != wholeRect) { wholeRect = r; report() }
            },
            leadingButton = {
                androidx.compose.material3.SplitButtonDefaults.LeadingButton(
                    onClick = { view.tick(Tick.Press); onClick() },
                    modifier = Modifier.height(46.dp).onGloballyPositioned {
                        val r = it.boundsInWindow()
                        if (r != leadingRect) { leadingRect = r; report() }
                    },
                    colors = colors
                ) {
                    Text(label, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.OnLime))
                }
            },
            trailingButton = {
                androidx.compose.material3.SplitButtonDefaults.TrailingButton(
                    checked = open,
                    onCheckedChange = { view.tick(Tick.Press); open = it },
                    modifier = Modifier.height(46.dp).onGloballyPositioned {
                        val r = it.boundsInWindow()
                        if (r != trailingRect) { trailingRect = r; report() }
                    },
                    colors = colors
                ) {
                    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, label = "split-arrow")
                    TagIcon(
                        com.microtag.R.drawable.ic_chevron_right, TagColors.OnLime,
                        Modifier.graphicsLayer { rotationZ = 90f + turn },
                        androidx.compose.material3.SplitButtonDefaults.TrailingIconSize
                    )
                }
            }
        )
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            shape = RoundedCornerShape(18.dp), containerColor = TagColors.Surface
        ) {
            options.forEach { (text, action) ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text(text, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White)) },
                    onClick = { open = false; action() }
                )
            }
        }
    }
}

/** One option of a small set. Selected fills with the accent. */
@Composable
fun FormChoice(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    Box(
        modifier.heightIn(min = 38.dp).clip(CircleShape)
            .background(if (selected) TagColors.Lime else androidx.compose.ui.graphics.Color.Transparent)
            .border(2.dp, if (selected) TagColors.Lime else TagColors.Outline, CircleShape)
            .clickable { view.tick(if (selected) Tick.Off else Tick.On); onClick() }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (selected) TagColors.OnLime else TagColors.White))
    }
}

@Composable
fun FormSwitch(title: String, sub: String?, checked: Boolean, icon: Int? = null, onChange: (Boolean) -> Unit) {
    FormPlate(onClick = { onChange(!checked) }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) TagIcon(icon, if (checked) TagColors.Lime else TagColors.Outline, Modifier.padding(end = 14.dp), size = 24.dp)
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(title, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TagColors.White))
                if (sub != null) Text(sub, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeightStyle = TagLines, lineHeight = 18.sp, color = TagColors.Outline))
            }
            TagSwitch(checked, onChange)
        }
    }
}

/** Choices that wrap onto new lines. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FormWrap(content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}

@Composable
fun FormGap(h: Int = 8) = Spacer(Modifier.height(h.dp))

@Composable
fun FormGapW(w: Int = 8) = Spacer(Modifier.width(w.dp))

val FormMono get() = TextStyle(fontFamily = TagFonts.data, fontWeight = FontWeight.Medium, fontSize = 12.sp, color = TagColors.Outline)


/**
 * A single-choice row as a Material 3 Expressive connected button group: toggle buttons side by side with small inner
 * corners that morph when pressed or picked. For short sets of up to four options; longer ones stay as wrapped chips.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TagSegments(options: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val view = LocalView.current
    androidx.compose.foundation.layout.Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(androidx.compose.material3.ButtonGroupDefaults.ConnectedSpaceBetween)
    ) {
        options.forEachIndexed { index, label ->
            androidx.compose.material3.ToggleButton(
                checked = index == selectedIndex,
                onCheckedChange = { view.tick(Tick.On); onSelect(index) },
                modifier = Modifier.weight(1f).semantics { role = androidx.compose.ui.semantics.Role.RadioButton },
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                shapes = when (index) {
                    0 -> androidx.compose.material3.ButtonGroupDefaults.connectedLeadingButtonShapes()
                    options.lastIndex -> androidx.compose.material3.ButtonGroupDefaults.connectedTrailingButtonShapes()
                    else -> androidx.compose.material3.ButtonGroupDefaults.connectedMiddleButtonShapes()
                },
                colors = androidx.compose.material3.ToggleButtonDefaults.colors(
                    containerColor = if (LocalFormWell.current) TagColors.Black else TagColors.Surface,
                    contentColor = TagColors.White,
                    checkedContainerColor = TagColors.Lime,
                    checkedContentColor = TagColors.OnLime
                )
            ) {
                // Fitted to the segment, so a longer label in a wide face shrinks instead of being cut off.
                FitText(AnnotatedString(label), TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = if (index == selectedIndex) TagColors.OnLime else TagColors.White), minSize = 9.sp, contentAlignment = Alignment.Center)
            }
        }
    }
}

