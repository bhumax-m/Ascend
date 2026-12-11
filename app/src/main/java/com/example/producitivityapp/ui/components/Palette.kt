package com.example.producitivityapp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.producitivityapp.data.PALETTE
import com.example.producitivityapp.fx.Sfx
import com.example.producitivityapp.fx.SoundFx

/** A grid of colour swatches (6 per row). */
@Composable
fun PalettePicker(selected: Long, onPick: (Long) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PALETTE.chunked(6).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    val on = c == selected
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .border(if (on) 2.dp else 1.dp, if (on) Color.White else Color(c).copy(alpha = .4f), CircleShape)
                            .padding(if (on) 4.dp else 3.dp)
                            .background(Color(c), CircleShape)
                            .clickable { SoundFx.play(Sfx.SELECT, gain = .5f); onPick(c) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (on) Text("✓", style = MaterialTheme.typography.labelLarge, color = Color.Black.copy(alpha = .7f))
                    }
                }
            }
        }
    }
}
