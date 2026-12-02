package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.LocalSemanticColors

/**
 * The Mizan design system components, ported same to same from the Mizan
 * app (com.shahabtech.mizan). Colors come from this app's Material color
 * scheme, which the theme builds from the same Mizan palette, so light
 * and dark match Mizan exactly: surface cards with a gold hairline
 * border, KPI cards with an accent bar, 48 dp buttons with 12 dp
 * rounding, outlined row actions and soft status chips.
 */

enum class MizanBtnKind { Primary, Confirm, Danger, Ghost }

@Composable
fun MizanCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.5.dp
    ) {
        Column(Modifier.padding(14.dp)) { content() }
    }
}

@Composable
fun MizanKpiCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color? = null
) {
    val bar = accent ?: MaterialTheme.colorScheme.secondary
    MizanCard(modifier) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(bar)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            label.uppercase(),
            fontSize = 10.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MizanButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: MizanBtnKind = MizanBtnKind.Primary,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val bg = when (kind) {
        MizanBtnKind.Primary -> scheme.tertiary
        MizanBtnKind.Confirm -> scheme.primary
        MizanBtnKind.Danger -> scheme.error
        MizanBtnKind.Ghost -> scheme.surface
    }
    val fg = when (kind) {
        MizanBtnKind.Primary -> scheme.onTertiary
        MizanBtnKind.Confirm -> scheme.onPrimary
        MizanBtnKind.Danger -> scheme.onError
        MizanBtnKind.Ghost -> scheme.tertiary
    }
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.height(48.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = bg, contentColor = fg),
        border = if (kind == MizanBtnKind.Ghost) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        } else {
            null
        },
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp, pressedElevation = 0.dp),
        contentPadding = PaddingValues(horizontal = 14.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(color = fg, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.5.sp,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Small outlined action button for card rows: clearly a button, never a bare text or a heavy block. */
@Composable
fun MizanOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: MizanBtnKind = MizanBtnKind.Primary,
    enabled: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val (accent, fg) = when (kind) {
        MizanBtnKind.Danger -> scheme.error to scheme.onErrorContainer
        MizanBtnKind.Confirm -> scheme.primary to scheme.onPrimaryContainer
        else -> scheme.tertiary to scheme.onTertiaryContainer
    }
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.dp, accent, RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = scheme.tertiaryContainer)
            ) { onClick() }
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun MizanStatusChip(text: String, bg: Color, fg: Color) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 3.dp)
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1, softWrap = false)
    }
}

/** Sale payment status chip on the Mizan semantic colors. */
@Composable
fun MizanSaleStatusChip(status: String) {
    val semantic = LocalSemanticColors.current
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (status.uppercase()) {
        "PAID" -> semantic.positiveBg to semantic.positive
        "PARTIAL" -> semantic.warningBg to semantic.warning
        "UNPAID" -> semantic.negativeBg to semantic.negative
        else -> scheme.surfaceVariant to scheme.onSurfaceVariant
    }
    MizanStatusChip(status, bg, fg)
}

@Composable
fun MizanSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (actionText != null && onAction != null) {
            Text(
                actionText,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onAction() }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/** Proper empty state: soft icon badge, a title and one short line. */
@Composable
fun MizanEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String = "",
    modifier: Modifier = Modifier
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = 38.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiaryContainer)
                .padding(18.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.height(30.dp)
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            title,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
        if (subtitle.isNotBlank()) {
            Spacer(Modifier.height(5.dp))
            Text(
                subtitle,
                fontSize = 12.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2
            )
        }
    }
}
