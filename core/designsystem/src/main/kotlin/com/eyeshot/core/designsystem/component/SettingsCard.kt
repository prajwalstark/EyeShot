package com.eyeshot.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eyeshot.core.common.Format
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.domain.model.CameraProfile
import com.eyeshot.domain.model.CameraSettings

/**
 * Displays a recommended configuration. Aperture appears only as a locked hardware fact, never as
 * something to adjust.
 */
@Composable
fun CameraSettingsCard(settings: CameraSettings, profile: CameraProfile, modifier: Modifier = Modifier, compact: Boolean = false) {
    GlassCard(modifier.fillMaxWidth(), highlight = true) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Eyebrow("Recommended on ${profile.name}")
                Text("${settings.resolution.label} · ${settings.frameRate} fps", style = MaterialTheme.typography.titleLarge)
            }
            if (settings.requiresSlowMotionMode) Tag("Slow-Mo mode", color = EyeColors.Info)
        }
        Spacer(Modifier.height(12.dp))
        val tiles = listOf(
            "Shutter" to settings.shutterLabel,
            "ISO" to "${settings.iso}",
            "WB" to "${settings.whiteBalanceK}K",
            "EV" to Format.ev(settings.exposureCompensation),
            "ND" to (settings.nd.filter?.name ?: "None"),
            "Angle" to "${settings.shutterAngle.toInt()}°",
        )
        tiles.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                row.forEach { (k, v) -> ValueTile(k, v, Modifier.weight(1f)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(EyeColors.Surface).padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Lock, null, tint = EyeColors.Muted, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(8.dp))
            Text("Aperture f/${profile.fixedAperture} is fixed on this camera — not adjustable", style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        }
        Spacer(Modifier.height(10.dp))
        KeyValueRow("Stabilisation", settings.stabilization)
        settings.fov?.let { KeyValueRow("Field of view", it) }
        KeyValueRow("Focus", settings.focus)
        KeyValueRow("Colour", settings.colorProfile)
        if (!compact) {
            KeyValueRow("ND reason", settings.nd.reason)
            if (settings.notes.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text("When to adjust", style = MaterialTheme.typography.labelLarge, color = EyeColors.Amber)
                BulletList(settings.notes)
            }
        }
        settings.warnings.forEach { w ->
            Row(Modifier.padding(top = 6.dp)) {
                Icon(Icons.Rounded.WarningAmber, null, tint = EyeColors.Warning, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(w, style = MaterialTheme.typography.bodySmall, color = EyeColors.Warning)
            }
        }
    }
}

@Composable
private fun ValueTile(label: String, value: String, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).background(EyeColors.Surface).padding(horizontal = 10.dp, vertical = 8.dp)) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = EyeColors.Muted)
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
