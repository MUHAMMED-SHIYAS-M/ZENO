package com.zeno.assistant.core.designsystem

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.PendingConfirmation
import com.zeno.assistant.core.common.ToolRiskLevel

@Composable
fun ZenoBackground(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF06091F),
                        ZenoColors.BackgroundPrimary,
                        ZenoColors.BackgroundDeep
                    )
                )
            )
    ) {
        // Subtle cosmic violet nebula glow (upper left, matching logo ring)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ZenoColors.AccentViolet.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = androidx.compose.ui.geometry.Offset(180f, 320f),
                        radius = 780f
                    )
                )
        )
        // Subtle electric sapphire-blue glow (upper right, matching logo star arc)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            ZenoColors.AccentCyan.copy(alpha = 0.12f),
                            Color.Transparent
                        ),
                        center = androidx.compose.ui.geometry.Offset(920f, 520f),
                        radius = 860f
                    )
                )
        )
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    borderColor: Color = ZenoColors.GlassBorder,
    containerColor: Color = ZenoColors.SurfaceGlass,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val clickableMod = if (onClick != null) modifier.clip(shape).clickable(onClick = onClick) else modifier
    Surface(
        modifier = clickableMod,
        shape = shape,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Box(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun StatusPill(
    label: String,
    dotColor: Color,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val mod = if (onClick != null) modifier.clip(CircleShape).clickable(onClick = onClick) else modifier
    Surface(
        modifier = mod,
        shape = CircleShape,
        color = ZenoColors.SurfaceGlassStrong,
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = ZenoColors.TextPrimary
            )
        }
    }
}

@Composable
fun AiTierBadge(tier: AiTier, modifier: Modifier = Modifier) {
    val color = when (tier) {
        AiTier.TIER0_RULES, AiTier.TIER1_LOCAL_LLM -> ZenoColors.StatusLocal
        AiTier.TIER2_CLOUD_GEMINI -> ZenoColors.StatusCloud
        AiTier.SYSTEM -> ZenoColors.AccentBlueMuted
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.4f))
    ) {
        Text(
            text = tier.shortLabel,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun ConfirmationCard(
    confirmation: PendingConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (confirmation.riskLevel == ToolRiskLevel.CRITICAL) {
        ZenoColors.StatusDanger
    } else {
        ZenoColors.StatusWarning
    }
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        borderColor = accent.copy(alpha = 0.65f),
        containerColor = Color(0xCC1B2238)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "${confirmation.riskLevel.label.uppercase()} RISK · CONFIRM ACTION",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            Text(
                text = confirmation.title,
                style = MaterialTheme.typography.titleMedium,
                color = ZenoColors.TextPrimary
            )
            Text(
                text = confirmation.description,
                style = MaterialTheme.typography.bodyMedium,
                color = ZenoColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(1f),
                    border = BorderStroke(1.dp, ZenoColors.GlassBorder),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Cancel", color = ZenoColors.TextSecondary)
                }
                Button(
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accent,
                        contentColor = ZenoColors.BackgroundPrimary
                    ),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("Confirm", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
