package com.eyeshot.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.eyeshot.core.designsystem.diagram.ShotPreview
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.domain.model.Difficulty
import com.eyeshot.domain.model.ShotTechnique

fun Difficulty.color(): Color = when (this) {
    Difficulty.BEGINNER -> EyeColors.Success
    Difficulty.INTERMEDIATE -> EyeColors.Warning
    Difficulty.ADVANCED -> EyeColors.Danger
}

/** Large card with a looping preview, used in horizontal carousels. */
@Composable
fun TechniqueCard(technique: ShotTechnique, onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = 260.dp, animate: Boolean = true) {
    Column(modifier.width(width).clip(CardShape).background(EyeColors.Surface).border(1.dp, Color.White.copy(alpha = 0.08f), CardShape).clickable(onClick = onClick)) {
        Box {
            ShotPreview(technique.animation, Modifier.fillMaxWidth(), playing = animate)
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f)), startY = 120f)))
            Row(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                if (technique.isFavorite) Icon(Icons.Rounded.Favorite, "Favourite", tint = EyeColors.Amber, modifier = Modifier.size(18.dp))
            }
            Text(
                technique.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(technique.summary, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Tag(technique.category.label.removeSuffix("s"), color = EyeColors.Muted)
                Tag(technique.difficulty.label, color = technique.difficulty.color())
            }
        }
    }
}

/** Compact list row with a small preview. */
@Composable
fun TechniqueRow(technique: ShotTechnique, onClick: () -> Unit, modifier: Modifier = Modifier, animate: Boolean = false) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(128.dp).clip(RoundedCornerShape(12.dp))) { ShotPreview(technique.animation, Modifier.fillMaxWidth(), playing = animate) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(technique.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (technique.isFavorite) { Spacer(Modifier.width(6.dp)); Icon(Icons.Rounded.Favorite, null, tint = EyeColors.Amber, modifier = Modifier.size(14.dp)) }
            }
            Text(technique.summary, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Tag(technique.difficulty.label, color = technique.difficulty.color())
        }
    }
}
