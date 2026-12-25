package com.microtag.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Material icon chooser for a rule: type in plain words and pick from a Material 3 dropdown. It lives in a file of its own, so
 * none of it is loaded until the Material option is chosen.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun MaterialIconPicker(
    label: String, pkg: String, sampleTitle: String, sampleText: String,
    materialName: String, status: String?, hint: Boolean = true, onChoose: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf(materialName.replace('_', ' ')) }
    val suggested = remember(pkg, label, sampleTitle, sampleText) { com.microtag.rules.MaterialIconIndex.suggest(label, pkg, sampleTitle, sampleText) }
    // The chosen name sitting in the field is not a search: the whole list is offered again.
    val query = if (typed == materialName.replace('_', ' ')) "" else typed
    val found = remember(query) { com.microtag.rules.MaterialIconIndex.search(query) }
    val well = if (LocalFormWell.current) TagColors.Black else TagColors.Surface
    val fieldColors = androidx.compose.material3.ExposedDropdownMenuDefaults.textFieldColors(
        focusedContainerColor = well, unfocusedContainerColor = well,
        focusedTextColor = TagColors.White, unfocusedTextColor = TagColors.White, cursorColor = TagColors.Lime,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
        focusedTrailingIconColor = TagColors.Outline, unfocusedTrailingIconColor = TagColors.Outline,
        focusedPlaceholderColor = TagColors.Dim, unfocusedPlaceholderColor = TagColors.Dim
    )
    // A Material 3 exposed dropdown: type in plain words, pick from a menu that floats over the page and moves nothing.
    androidx.compose.material3.ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        androidx.compose.material3.TextField(
            value = typed, onValueChange = { typed = it; expanded = true },
            modifier = Modifier.fillMaxWidth().menuAnchor(androidx.compose.material3.ExposedDropdownMenuAnchorType.PrimaryEditable),
            singleLine = true, shape = RoundedCornerShape(18.dp), colors = fieldColors,
            textStyle = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = TagColors.White),
            placeholder = { Text(if (hint) "Say what it is: car, money, parcel…" else "Icon name, like parcel", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = TagColors.Dim)) },
            trailingIcon = { androidx.compose.material3.ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) }
        )
        ExposedDropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(20.dp), containerColor = TagColors.Surface
        ) {
            @Composable
            fun Header(t: String) = Text(
                t.uppercase(), Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp),
                style = TextStyle(fontFamily = TagFonts.mono, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.2.sp, color = TagColors.Outline)
            )
            @Composable
            fun Item(e: com.microtag.rules.MaterialIconIndex.Entry) = androidx.compose.material3.DropdownMenuItem(
                text = {
                    Column {
                        Text(e.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White))
                        Text(e.words, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FormMono)
                    }
                },
                onClick = { typed = e.label; expanded = false; onChoose(e.name) },
                trailingIcon = if (materialName == e.name) { { Text("✓", style = TextStyle(fontSize = 16.sp, color = TagColors.Lime)) } } else null
            )
            if (query.isBlank()) {
                if (suggested.isNotEmpty()) {
                    Header("For this notification")
                    suggested.forEach { Item(it) }
                    Header("All icons")
                }
                com.microtag.rules.MaterialIconIndex.ALL.take(60).forEach { Item(it) }
                Header("Type a word to narrow it down")
            } else {
                found.take(40).forEach { Item(it) }
                val raw = query.trim().lowercase().replace(' ', '_')
                if (found.isEmpty()) Header("Nothing matches those words")
                if (com.microtag.rules.MaterialIcons.valid(raw) && found.none { it.name == raw }) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = { Text("Use the exact name “$raw”", style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.Lime)) },
                        onClick = { typed = raw.replace('_', ' '); expanded = false; onChoose(raw) }
                    )
                }
            }
        }
    }
    status?.let { FormCaption(it) }
        ?: if (hint) FormCaption(if (materialName.isBlank()) "The icon is fetched from Google’s Material Symbols once and kept on this phone. It is not part of the app." else "Saved on this phone: $materialName.") else Unit
}
