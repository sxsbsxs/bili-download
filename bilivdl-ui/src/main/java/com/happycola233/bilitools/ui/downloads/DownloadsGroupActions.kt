package com.happycola233.bilitools.ui.downloads

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sxsbsxs.bilivdl.ui.R
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

private val GroupActionButtonHeight = 42.dp

@Composable
internal fun DownloadsGroupActions(
    reparseEnabled: Boolean,
    shareEnabled: Boolean,
    openEnabled: Boolean,
    deleteEnabled: Boolean,
    onReparse: () -> Unit,
    onShare: () -> Unit,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onShowDetails: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        GroupActionButton(
            iconRes = R.drawable.bt_ic_play_arrow_24,
            text = "打开",
            enabled = openEnabled,
            emphasized = true,
            onClick = onOpen,
        )
        GroupActionButton(
            iconRes = R.drawable.bt_ic_share_24,
            text = "分享",
            enabled = shareEnabled,
            onClick = onShare,
        )
        GroupActionButton(
            iconRes = R.drawable.bt_ic_delete_outline_rounded_24,
            text = "删除",
            enabled = deleteEnabled,
            destructive = true,
            onClick = onDelete,
        )
        GroupActionButton(
            iconRes = R.drawable.ic_restart_alt_24,
            text = stringResource(R.string.downloads_reparse),
            enabled = reparseEnabled,
            onClick = onReparse,
        )
        GroupActionButton(
            iconRes = R.drawable.ic_info_24,
            text = stringResource(R.string.downloads_view_details),
            onClick = onShowDetails,
        )
    }
}

@Composable
private fun GroupActionButton(
    @DrawableRes iconRes: Int,
    text: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    emphasized: Boolean = false,
    destructive: Boolean = false,
) {
    val haptics = rememberAppHaptics()
    val foreground = when {
        destructive -> MaterialTheme.colorScheme.error
        emphasized -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val container = when {
        emphasized -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.White
    }
    Surface(
        onClick = {
            haptics.tap()
            onClick()
        },
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        color = container,
        contentColor = foreground,
        border = BorderStroke(
            1.dp,
            when {
                emphasized -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                destructive -> MaterialTheme.colorScheme.error.copy(alpha = 0.24f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
            }
        ),
        modifier = Modifier.heightIn(min = GroupActionButtonHeight),
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(painterResource(iconRes), null, Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
        }
    }
}
