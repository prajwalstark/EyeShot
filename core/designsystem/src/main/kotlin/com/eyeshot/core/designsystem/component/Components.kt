package com.eyeshot.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.eyeshot.core.designsystem.theme.EyeColors
import com.eyeshot.domain.model.DataOrigin
import java.io.File

val CardShape = RoundedCornerShape(20.dp)

/** Frosted-glass card: translucent fill, hairline highlight border. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val border = if (highlight) Brush.linearGradient(listOf(EyeColors.Amber.copy(alpha = 0.7f), EyeColors.Amber.copy(alpha = 0.1f)))
    else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.04f)))
    Column(
        modifier
            .clip(CardShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF17171B), Color(0xFF0E0E11))))
            .border(BorderStroke(1.dp, border), CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EyeColors.Muted)
        }
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action) }
    }
}

@Composable
fun Eyebrow(text: String, color: Color = EyeColors.Amber) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
fun Tag(text: String, modifier: Modifier = Modifier, color: Color = EyeColors.Muted, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f))
            .border(1.dp, color.copy(alpha = 0.25f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(12.dp), tint = color); Spacer(Modifier.width(4.dp)) }
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** Confidence as a coloured tag. Low confidence is shown honestly as a guess. */
@Composable
fun ConfidenceTag(confidence: Float, modifier: Modifier = Modifier) {
    val (label, color) = when {
        confidence <= 0.01f -> "Not detected" to EyeColors.Faint
        confidence < 0.4f -> "Low · ${(confidence * 100).toInt()}%" to EyeColors.Danger
        confidence < 0.65f -> "Medium · ${(confidence * 100).toInt()}%" to EyeColors.Warning
        else -> "High · ${(confidence * 100).toInt()}%" to EyeColors.Success
    }
    Tag(label, modifier, color)
}

@Composable
fun OriginTag(origin: DataOrigin, modifier: Modifier = Modifier) {
    val color = when (origin) {
        DataOrigin.DETECTED -> EyeColors.Info
        DataOrigin.USER_EDITED -> EyeColors.Amber
        DataOrigin.MANUAL -> EyeColors.Muted
        DataOrigin.DEMO -> EyeColors.Danger
    }
    Tag(origin.label, modifier, color)
}

@Composable
fun SampleDataBanner(modifier: Modifier = Modifier, text: String = "Sample data — these shots were written by hand as an example. They were not produced by analysing a video.") {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(EyeColors.Danger.copy(alpha = 0.12f))
            .border(1.dp, EyeColors.Danger.copy(alpha = 0.3f), RoundedCornerShape(14.dp)).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Info, null, tint = EyeColors.Danger, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = EyeColors.Text)
    }
}

@Composable
fun MessageBanner(text: String, modifier: Modifier = Modifier, color: Color = EyeColors.Warning, icon: ImageVector = Icons.Rounded.ErrorOutline, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.1f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(14.dp)).padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = EyeColors.Text, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = color) }
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, icon: ImageVector? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (icon != null) {
            Box(Modifier.size(64.dp).clip(CircleShape).background(EyeColors.AmberDim), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = EyeColors.Amber, modifier = Modifier.size(30.dp))
            }
            Spacer(Modifier.height(16.dp))
        }
        Text(title, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

/** Image from a local file path with a dark placeholder. */
@Composable
fun Thumbnail(path: String?, modifier: Modifier = Modifier, contentDescription: String? = null, placeholder: @Composable BoxScope.() -> Unit = {}) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF111114)), contentAlignment = Alignment.Center) {
        if (path != null && File(path).exists()) {
            AsyncImage(model = File(path), contentDescription = contentDescription, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
        } else placeholder()
    }
}

@Composable
fun KeyValueRow(label: String, value: String, modifier: Modifier = Modifier, valueColor: Color = EyeColors.Text, mono: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EyeColors.Muted, modifier = Modifier.weight(0.42f))
        Text(
            value, style = if (mono) com.eyeshot.core.designsystem.theme.TimecodeStyle.copy(fontSize = MaterialTheme.typography.bodyMedium.fontSize) else MaterialTheme.typography.bodyMedium,
            color = valueColor, fontWeight = FontWeight.Medium, modifier = Modifier.weight(0.58f),
        )
    }
}

@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black),
    )
}

@Composable
fun NumberedStep(number: Int, text: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Box(Modifier.size(24.dp).clip(CircleShape).background(EyeColors.AmberDim), contentAlignment = Alignment.Center) {
            Text("$number", style = MaterialTheme.typography.labelMedium, color = EyeColors.Amber)
        }
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
fun BulletList(items: List<String>, color: Color = EyeColors.Amber) {
    items.forEach {
        Row(Modifier.padding(vertical = 4.dp)) {
            Box(Modifier.padding(top = 7.dp).size(6.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Text(it, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun PaletteSwatches(colors: List<Int>, modifier: Modifier = Modifier, height: Dp = 22.dp) {
    Row(modifier.clip(RoundedCornerShape(8.dp)).height(height)) {
        colors.forEach { Box(Modifier.weight(1f).fillMaxHeight().background(Color(it))) }
    }
}

/** Generic chooser: a tonal button that opens a menu. */
@Composable
fun <T> ChoiceButton(label: String, value: T, options: List<T>, display: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = EyeColors.Muted)
        Spacer(Modifier.height(4.dp))
        Box {
            FilledTonalButton(onClick = { open = true }, shape = RoundedCornerShape(12.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Text(display(value), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { o -> DropdownMenuItem(text = { Text(display(o)) }, onClick = { onSelect(o); open = false }) }
            }
        }
    }
}
