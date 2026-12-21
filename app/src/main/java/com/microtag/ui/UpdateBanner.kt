package com.microtag.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.microtag.update.UpdateChecker
import com.microtag.update.UpdateInstaller

/** Shown on the main screen when the last check found a newer release. One button: download, check, install. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier, refresh: Int = 0) {
    val context = LocalContext.current
    val release = remember(refresh) { UpdateChecker.pending(context) } ?: return
    var state by remember { mutableStateOf<UpdateInstaller.State>(UpdateInstaller.State.Idle) }
    val busy = state is UpdateInstaller.State.Downloading || state is UpdateInstaller.State.Installing
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(TagColors.Surface).padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "TAG ${release.tag.removePrefix("v")} is out",
                style = TextStyle(fontFamily = Montserrat, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TagColors.White)
            )
            Text(
                when (val s = state) {
                    is UpdateInstaller.State.Downloading -> "Downloading ${s.percent}%"
                    UpdateInstaller.State.Installing -> "Handing it to Android…"
                    UpdateInstaller.State.NeedsPermission -> "Allow TAG to install updates, then tap again."
                    is UpdateInstaller.State.Failed -> s.reason
                    UpdateInstaller.State.Idle -> "Installs over this one. Your settings stay."
                },
                style = FormMono
            )
        }
        FormButton(
            if (state == UpdateInstaller.State.NeedsPermission && !UpdateInstaller.canInstall(context)) "Allow" else "Update",
            {
                if (!UpdateInstaller.canInstall(context)) { state = UpdateInstaller.State.NeedsPermission; UpdateInstaller.openInstallPermission(context) }
                else UpdateInstaller.start(context, release) { state = it }
            },
            enabled = !busy
        )
    }
}
