package com.happycola233.bilitools.ui.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.sxsbsxs.bilivdl.ui.R
import com.happycola233.bilitools.ui.haptics.rememberAppHaptics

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
    val haptics = rememberAppHaptics()
    var moreExpanded by remember { mutableStateOf(false) }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = { haptics.tap(); onOpen() },
            enabled = openEnabled,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            Icon(painterResource(R.drawable.bt_ic_play_arrow_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("打开")
        }
        OutlinedButton(
            onClick = { haptics.tap(); onShare() },
            enabled = shareEnabled,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        ) {
            Icon(painterResource(R.drawable.bt_ic_share_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("分享")
        }
        OutlinedButton(
            onClick = { haptics.tap(); onDelete() },
            enabled = deleteEnabled,
            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.42f)),
            colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
            ),
        ) {
            Icon(painterResource(R.drawable.bt_ic_delete_outline_rounded_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text("删除")
        }
        androidx.compose.foundation.layout.Box {
            IconButton(
                onClick = { haptics.tap(); moreExpanded = true },
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = "更多下载操作"
                },
            ) {
                Icon(
                    painterResource(R.drawable.bt_ic_more_horiz_24),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = moreExpanded,
                onDismissRequest = { moreExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.downloads_reparse)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_restart_alt_24), null) },
                    enabled = reparseEnabled,
                    onClick = {
                        moreExpanded = false
                        haptics.tap()
                        onReparse()
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.downloads_view_details)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_info_24), null) },
                    onClick = {
                        moreExpanded = false
                        haptics.tap()
                        onShowDetails()
                    },
                )
            }
        }
    }
}
