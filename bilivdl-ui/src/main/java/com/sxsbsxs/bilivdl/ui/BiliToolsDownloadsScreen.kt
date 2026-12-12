package com.sxsbsxs.bilivdl.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.happycola233.bilitools.data.model.DownloadGroup
import com.happycola233.bilitools.data.model.DownloadItem
import com.happycola233.bilitools.data.model.DownloadMediaParams
import com.happycola233.bilitools.data.model.DownloadStatus
import com.happycola233.bilitools.data.model.DownloadTaskType
import com.happycola233.bilitools.ui.downloads.DownloadSectionType
import com.happycola233.bilitools.ui.theme.AppSurfaces
import com.happycola233.bilitools.ui.downloads.DownloadsListContent

/**
 * Direct BiliTools DownloadsListContent transplant, connected to BiliDl's
 * existing WorkManager/Room task stream via an explicit model adapter.
 *
 * Upstream: happycola233/BiliTools
 * Fixed upstream commit: 9137ae1b6a4e1bf5a56fe0dbac2cf898be065185
 * Source: app/src/main/java/com/happycola233/bilitools/ui/downloads/DownloadsListContent.kt
 * GPL-3.0; source attribution and license retained in third_party/ui-transplants/bilitools.
 */
@Composable
internal fun BiliToolsDownloadsScreen(host: BiliVdlUiHost, version: Int) {
    var tasks by remember { mutableStateOf<List<BiliVdlDownloadTask>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectedGroupIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var expandedGroupIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var collapsedSections by remember { mutableStateOf<Set<DownloadSectionType>>(emptySet()) }
    var swipedGroupId by remember { mutableStateOf<Long?>(null) }
    var refreshInFlight by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf(false) }
    var refreshRequestId by remember { mutableStateOf(0) }
    val main = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    val refreshScope = rememberCoroutineScope()

    fun refresh(showLoading: Boolean = true) {
        if (refreshInFlight) return
        val requestId = refreshRequestId + 1
        refreshRequestId = requestId
        refreshInFlight = true
        loadError = false
        if (showLoading && tasks.isEmpty()) loading = true
        try {
            host.loadDownloadTasks { value ->
                main.post {
                    // Ignore a late response from a request that already timed out
                    // and was superseded by a newer refresh.
                    if (requestId == refreshRequestId) {
                        tasks = value
                        loading = false
                        refreshInFlight = false
                        loadError = false
                    }
                }
            }
            // A missing callback must never leave the page in a permanent spinner
            // state. The next polling cycle can retry without requiring app restart.
            refreshScope.launch {
                delay(8_000)
                if (requestId == refreshRequestId && refreshInFlight) {
                    refreshInFlight = false
                    loading = false
                    loadError = true
                }
            }
        } catch (error: Throwable) {
            if (requestId == refreshRequestId) {
                refreshInFlight = false
                loading = false
                loadError = true
            }
            android.util.Log.e("BiliDlDownloads", "Unable to refresh download tasks", error)
        }
    }

    // The host exposes a snapshot callback rather than a Room Flow. Poll while
    // this retained tab is composed so terminal WorkManager/Room transitions
    // reach the list without requiring the user to refresh or reopen the page.
    LaunchedEffect(version) {
        refresh()
        while (true) {
            delay(1_000)
            refresh(showLoading = false)
        }
    }

    val groups = remember(tasks) {
        tasks.mapIndexed { index, task ->
            // Older/partially migrated rows can have an empty task ID. Never let
            // those rows collapse onto the same Compose identity.
            val groupId = stableBiliTaskId(task.id.ifBlank { "legacy-$index" })
            val status = when (task.status.lowercase()) {
                "downloading", "running" -> DownloadStatus.Running
                "completed", "success" -> DownloadStatus.Success
                "failed" -> DownloadStatus.Failed
                "paused" -> DownloadStatus.Paused
                "cancelled" -> DownloadStatus.Cancelled
                else -> DownloadStatus.Pending
            }
            val speedBytesPerSec = if (status == DownloadStatus.Running) {
                parseDownloadSpeedBytesPerSec(task.detail)
            } else {
                0L
            }
            val taskItem = DownloadItem(
                id = groupId,
                groupId = groupId,
                taskType = DownloadTaskType.AudioVideo,
                title = task.title,
                fileName = task.title,
                url = "",
                status = status,
                progress = task.progress.coerceIn(0, 100),
                progressIndeterminate = false,
                downloadedBytes = 0L,
                totalBytes = 0L,
                speedBytesPerSec = speedBytesPerSec,
                etaSeconds = null,
                localUri = task.savedUri,
                outputMissing = status == DownloadStatus.Success && task.savedUri.isNullOrBlank(),
                userPaused = status == DownloadStatus.Paused,
                errorMessage = task.detail.takeIf { status == DownloadStatus.Failed && it.isNotBlank() },
                statusDetail = task.detail.takeIf { it.isNotBlank() },
                mediaParams = DownloadMediaParams(resolution = task.quality.takeIf { it.isNotBlank() })
            )
            DownloadGroup(
                id = groupId,
                title = task.title,
                subtitle = listOf(task.quality, task.uploader).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() },
                coverUrl = task.coverUrl,
                createdAt = 0L,
                tasks = listOf(taskItem)
            )
        }
    }
    val taskByGroup = remember(tasks) {
        tasks.mapIndexed { index, task ->
            stableBiliTaskId(task.id.ifBlank { "legacy-$index" }) to task
        }.toMap()
    }

    LaunchedEffect(groups) {
        expandedGroupIds = groups.mapTo(linkedSetOf()) { it.id }
        selectedGroupIds = selectedGroupIds.intersect(groups.mapTo(hashSetOf()) { it.id })
        if (swipedGroupId != null && groups.none { it.id == swipedGroupId }) swipedGroupId = null
    }

    val runningCount = tasks.count { it.status.lowercase() in setOf("downloading", "running", "queued", "waiting", "paused") }
    val completedCount = tasks.count { it.status.equals("completed", true) }
    val failedCount = tasks.count { it.status.equals("failed", true) }

    Column(Modifier.fillMaxSize().background(AppSurfaces.pageContainerColor)) {
        Row(
            Modifier.fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.lg, bottom = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("下载", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurface, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text("管理你的离线视频与下载任务", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selectionMode) {
                TextButtonCompat(
                    label = "全选",
                    onClick = { selectedGroupIds = groups.mapTo(linkedSetOf()) { it.id } }
                )
                IconButton(onClick = {
                    selectionMode = false
                    selectedGroupIds = emptySet()
                }) {
                    Icon(Icons.Default.Close, "退出选择", tint = MaterialTheme.colorScheme.onSurface)
                }
            } else {
                IconButton(onClick = { refresh() }, enabled = !refreshInFlight) {
                    Icon(Icons.Default.Refresh, "刷新下载", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { selectionMode = true }) {
                    Icon(Icons.Default.SelectAll, "选择任务", tint = MaterialTheme.colorScheme.onSurface)
                }
            }
        }
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.sm)
                .animateContentSize(),
            shape = RoundedCornerShape(20.dp),
            color = AppSurfaces.cardContainerColor,
            shadowElevation = 0.dp
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = Spacing.md, vertical = Spacing.md),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DownloadStatusMetric("进行中", runningCount, MaterialTheme.colorScheme.primary)
                Box(Modifier.width(1.dp).height(30.dp).background(MaterialTheme.colorScheme.outlineVariant))
                DownloadStatusMetric("已完成", completedCount, MaterialTheme.colorScheme.tertiary)
                Box(Modifier.width(1.dp).height(30.dp).background(MaterialTheme.colorScheme.outlineVariant))
                DownloadStatusMetric("失败", failedCount, MaterialTheme.colorScheme.error)
            }
        }
        if (loading && tasks.isEmpty()) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else if (loadError && groups.isEmpty()) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    }
                    Text("下载记录暂时无法加载", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium)
                    Text("读取超时或暂时发生错误。可以重试，不需要退出应用。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { refresh() }) { Text("重新加载") }
                }
            }
        } else if (groups.isEmpty()) {
            androidx.compose.foundation.layout.Box(
                Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier.size(64.dp).clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Download, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
                    }
                    Text("暂无下载任务", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                    Text("解析视频后，下载任务会显示在这里", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            DownloadsListContent(
                groups = groups,
                selectionMode = selectionMode,
                selectedGroupIds = selectedGroupIds,
                expandedGroupIds = expandedGroupIds,
                collapsedSections = collapsedSections,
                swipedGroupId = swipedGroupId,
                contentTopPadding = Spacing.xs,
                listBottomPadding = Spacing.lg,
                onToggleSection = { type ->
                    collapsedSections = if (type in collapsedSections) collapsedSections - type else collapsedSections + type
                },
                onToggleGroupExpanded = { id ->
                    expandedGroupIds = if (id in expandedGroupIds) expandedGroupIds - id else expandedGroupIds + id
                },
                onSwipedGroupChange = { swipedGroupId = it },
                onGroupSelectionToggle = { id ->
                    selectedGroupIds = if (id in selectedGroupIds) selectedGroupIds - id else selectedGroupIds + id
                },
                onGroupDelete = { group, deleteFiles ->
                    taskByGroup[group.id]?.let { host.deleteDownload(it.id, deleteFiles) }
                    refresh()
                },
                onGroupPause = { group -> taskByGroup[group.id]?.let { host.pauseDownload(it.id) }; refresh() },
                onGroupResume = { group -> taskByGroup[group.id]?.let { host.resumeDownload(it.id) }; refresh() },
                onGroupReparse = { group -> taskByGroup[group.id]?.let { host.reparseDownload(it.id) } },
                onGroupShare = { group -> taskByGroup[group.id]?.let { host.shareDownloadedTask(it.id) } },
                onGroupOpen = { group -> taskByGroup[group.id]?.let { task -> if (task.status.equals("completed", true)) host.openDownloadedTask(task.id) } },
                onGroupShowDetails = { group -> taskByGroup[group.id]?.let { host.openDownloadDetails(it.id) } },
                onTaskPauseResume = { item ->
                    val task = taskByGroup[item.groupId]
                    if (task != null) {
                        if (item.status == DownloadStatus.Running || item.status == DownloadStatus.Pending) host.pauseDownload(task.id)
                        else host.resumeDownload(task.id)
                    }
                    refresh()
                },
                onTaskRetry = { item ->
                    taskByGroup[item.groupId]?.let { host.resumeDownload(it.id) }
                    refresh()
                },
                onTaskClick = { item, _ ->
                    taskByGroup[item.groupId]?.let { task ->
                        if (task.status.equals("completed", true)) host.openDownloadedTask(task.id)
                        else host.openDownloadDetails(task.id)
                    }
                },
                onDragSelectionStart = { anchor ->
                    selectionMode = true
                    selectedGroupIds = setOf(anchor)
                },
                onDragSelectionRange = { selectedGroupIds = it },
                onDragSelectionEnd = { }
            )
        }
    }
}

@Composable
private fun DownloadStatusMetric(label: String, value: Int, accent: Color) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier.widthIn(min = 72.dp)
    ) {
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = accent, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
    }
}

private val downloadSpeedPattern = Regex(
    """(\d+(?:\.\d+)?)\s*(B|KiB|MiB|GiB|TiB|KB|MB|GB|TB)/s""",
    RegexOption.IGNORE_CASE
)

private fun parseDownloadSpeedBytesPerSec(detail: String): Long =
    downloadSpeedPattern.findAll(detail).sumOf { match ->
        val value = match.groupValues[1].toDoubleOrNull() ?: 0.0
        val factor = when (match.groupValues[2].uppercase()) {
            "B" -> 1.0
            "KIB" -> 1024.0
            "MIB" -> 1024.0 * 1024.0
            "GIB" -> 1024.0 * 1024.0 * 1024.0
            "TIB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            "KB" -> 1000.0
            "MB" -> 1000.0 * 1000.0
            "GB" -> 1000.0 * 1000.0 * 1000.0
            "TB" -> 1000.0 * 1000.0 * 1000.0 * 1000.0
            else -> 0.0
        }
        (value * factor).toLong()
    }

private fun stableBiliTaskId(value: String): Long {
    var hash = 1469598103934665603L
    value.forEach { char ->
        hash = (hash xor char.code.toLong()) * 1099511628211L
    }
    return hash and Long.MAX_VALUE
}

@Composable
private fun TextButtonCompat(label: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) {
        Text(label, color = MaterialTheme.colorScheme.primary)
    }
}


@Preview(showBackground = true)
@Composable
private fun DownloadStatusMetricPreview() {
    BiliVdlTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            DownloadStatusMetric("进行中", 2, MaterialTheme.colorScheme.primary)
            DownloadStatusMetric("已完成", 8, MaterialTheme.colorScheme.tertiary)
        }
    }
}
