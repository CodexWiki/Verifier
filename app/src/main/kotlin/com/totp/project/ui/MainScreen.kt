package com.totp.project.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.totp.project.IntentBridge
import com.totp.project.R
import com.totp.project.data.VaultStore
import com.totp.project.otp.ImportParser
import com.totp.project.otp.OtpEntry
import com.totp.project.otp.OtpType
import com.totp.project.otp.VaultSnapshot
import com.totp.project.otp.ViewMode
import com.totp.project.security.SettingsStore
import com.totp.project.ui.theme.VerifierTheme
import com.totp.project.util.ClipboardHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    snapshot: VaultSnapshot,
    onOpenSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onEditEntry: (String?) -> Unit,
    onScan: () -> Unit,
    onManualAdd: () -> Unit,
    onOpenDeviceInfo: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val snackbar = remember { SnackbarHostState() }
    val settings by SettingsStore.settings.collectAsState()

    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    var groupFilter by remember { mutableStateOf<String?>(null) }
    var favoriteOnly by remember { mutableStateOf(false) }
    var fabMenu by remember { mutableStateOf(false) }
    var importDialog by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<OtpEntry?>(null) }
    var qrTarget by remember { mutableStateOf<OtpEntry?>(null) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showGroupPicker by remember { mutableStateOf(false) }
    var showBatchDelete by remember { mutableStateOf(false) }
    var revealedId by remember { mutableStateOf<String?>(null) }
    var revealedAt by remember { mutableStateOf(0L) }

    // 只按整秒推进：验证码最长 1 秒变一次，200ms 刷新会让整张列表每秒重组 5 次
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            val current = System.currentTimeMillis()
            value = current
            delay(1000L - (current % 1000L))
        }
    }

    LaunchedEffect(Unit) {
        IntentBridge.pendingUri.collect { raw ->
            if (raw.isNullOrBlank()) return@collect
            IntentBridge.clear()
            // 迁移二维码（otpauth-migration）要解 Base32 + protobuf，属于重活，不能留在主线程
            val imported = withContext(Dispatchers.Default) {
                runCatching { ImportParser.parseText(raw) }.getOrDefault(emptyList())
            }
            if (imported.isEmpty()) {
                snackbar.showSnackbar(msg("无法识别的内容，请确认是 otpauth 链接或有效二维码"))
            } else {
                VaultStore.addAll(imported)
                snackbar.showSnackbar(msg("已导入 ${imported.size} 个账户"))
            }
        }
    }

    val filtered = remember(snapshot.entries, query, groupFilter, favoriteOnly, settings.sortMode) {
        var list = snapshot.entries
        if (favoriteOnly) list = list.filter { it.favorite }
        when (groupFilter) {
            null -> Unit
            "unfiled" -> list = list.filter { it.groupId == null }
            else -> list = list.filter { it.groupId == groupFilter }
        }
        if (query.isNotBlank()) {
            val q = query.trim().lowercase()
            list = list.filter {
                it.issuer.lowercase().contains(q) ||
                    it.account.lowercase().contains(q) ||
                    it.note.lowercase().contains(q) ||
                    it.tags.any { tag -> tag.lowercase().contains(q) }
            }
        }
        when (settings.sortMode) {
            1 -> list.sortedBy { it.displayName.lowercase() }
            2 -> list.sortedBy { it.account.lowercase() }
            3 -> list.sortedByDescending { it.favorite }
            else -> list
        }
    }

    // 验证码本身是 HMAC 运算，也属于“不许在主线程做的活”：
    // 每秒把过滤后的整批账户丢到 Default 线程算好，再整体回写。
    // 计算期间沿用上一秒的结果，不会闪出占位符。
    var codes by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(filtered, now) {
        val list = filtered
        val stamp = now
        codes = withContext(Dispatchers.Default) {
            list.associate { entry ->
                entry.id to runCatching { entry.codeAt(stamp) }.getOrElse { "------" }
            }
        }
    }

    fun copy(entry: OtpEntry) {
        val code = runCatching { entry.codeAt(System.currentTimeMillis()) }.getOrNull() ?: return
        if (entry.type == OtpType.HOTP && settings.hotpAutoIncrement) VaultStore.incrementCounter(entry.id)
        ClipboardHelper.copy(context, code, settings.clipboardClearSeconds)
        if (settings.hapticFeedback) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { snackbar.showSnackbar(msg("已复制 ${entry.displayName} 的验证码")) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (selection.isNotEmpty()) {
                        Column {
                            Text("已选择 ${selection.size} 项", fontWeight = FontWeight.SemiBold)
                            Text(
                                "点按卡片可继续选择",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Image(
                                painter = painterResource(R.drawable.verifier_logo),
                                contentDescription = msg("Verifier"),
                                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.height(30.dp)
                            )
                            Column {
                                Text("Verifier", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${snapshot.entries.size} 个账户 · ${if (snapshot.encrypted) "已加密" else "未加密"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (selection.isNotEmpty()) {
                        IconButton(onClick = { VaultStore.setFavoriteMany(selection, true); selection = emptySet() }) {
                            Icon(Icons.Filled.Star, contentDescription = msg("收藏所选"))
                        }
                        IconButton(onClick = { showGroupPicker = true }) {
                            Icon(Icons.Filled.Folder, contentDescription = msg("移动到分组"))
                        }
                        IconButton(onClick = { showBatchDelete = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = msg("删除所选"))
                        }
                        IconButton(onClick = { selection = emptySet() }) {
                            Icon(Icons.Filled.Close, contentDescription = msg("退出多选"))
                        }
                    } else {
                        IconButton(onClick = { searchOpen = !searchOpen; if (!searchOpen) query = "" }) {
                            Icon(if (searchOpen) Icons.Filled.Close else Icons.Filled.Search, contentDescription = msg("搜索"))
                        }
                        IconButton(onClick = onOpenAbout) {
                            Icon(Icons.Filled.Info, contentDescription = msg("关于"))
                        }
                        IconButton(onClick = onOpenSettings) {
                            Icon(Icons.Filled.Settings, contentDescription = msg("设置"))
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            androidx.compose.material3.SmallFloatingActionButton(onClick = onOpenDeviceInfo) {
                Icon(Icons.Filled.Smartphone, contentDescription = msg("设备信息"))
            }
            Box {
                FloatingActionButton(onClick = { fabMenu = true }) {
                    Icon(Icons.Filled.Add, contentDescription = msg("添加"))
                }
                DropdownMenu(expanded = fabMenu, onDismissRequest = { fabMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("扫描二维码") },
                        leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                        onClick = { fabMenu = false; onScan() }
                    )
                    DropdownMenuItem(
                        text = { Text("手动输入密钥") },
                        leadingIcon = { Icon(Icons.Filled.VpnKey, contentDescription = null) },
                        onClick = { fabMenu = false; onManualAdd() }
                    )
                    DropdownMenuItem(
                        text = { Text("粘贴 / 文本导入") },
                        leadingIcon = { Icon(Icons.Filled.ContentPaste, contentDescription = null) },
                        onClick = { fabMenu = false; importDialog = true }
                    )
                }
            }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            if (searchOpen) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索账户、发行方或备注") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = groupFilter == null,
                    onClick = { groupFilter = null },
                    label = { Text("全部") }
                )
                FilterChip(
                    selected = favoriteOnly,
                    onClick = { favoriteOnly = !favoriteOnly },
                    label = { Text("收藏") },
                    leadingIcon = {
                        Icon(
                            if (favoriteOnly) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
                if (snapshot.entries.any { it.groupId == null }) {
                    FilterChip(
                        selected = groupFilter == "unfiled",
                        onClick = { groupFilter = if (groupFilter == "unfiled") null else "unfiled" },
                        label = { Text("未分组") }
                    )
                }
                snapshot.groups.forEach { group ->
                    FilterChip(
                        selected = groupFilter == group.id,
                        onClick = { groupFilter = if (groupFilter == group.id) null else group.id },
                        label = { Text(group.name) }
                    )
                }
            }

            if (snapshot.entries.isEmpty()) {
                // 这里以前写成 EmptyState { onScan() }：action 是 @Composable 参数，
                // 空列表时组合阶段就把 onScan() 执行了，于是每次进首页都被强制弹到相机页。
                // 现在改成真正的按钮，只有用户点了才进扫码。
                EmptyState(
                    title = "还没有添加任何账户",
                    subtitle = "扫描网站提供的二维码，或手动输入密钥。支持 TOTP、HOTP、Steam、Yandex 与 mOTP。",
                    action = {
                        androidx.compose.material3.Button(onClick = onScan) {
                            Text("扫描二维码")
                        }
                        androidx.compose.material3.OutlinedButton(onClick = onManualAdd) {
                            Text("手动输入密钥")
                        }
                    }
                )
            } else if (filtered.isEmpty()) {
                EmptyState(
                    title = "没有匹配的账户",
                    subtitle = "换个关键词或分组筛选试试。"
                )
            } else {
                if (settings.viewMode == ViewMode.TILES) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        gridItems(filtered, key = { it.id }) { entry ->
                            EntryTile(
                                entry = entry,
                                code = codes[entry.id] ?: "------",
                                now = now,
                                grouping = settings.codeGrouping,
                                masked = settings.tapToReveal && revealedId != entry.id,
                                onCopy = {
                                    if (settings.tapToReveal && revealedId != entry.id) {
                                        revealedId = entry.id
                                        revealedAt = System.currentTimeMillis()
                                    } else {
                                        copy(entry)
                                    }
                                },
                                onLongClick = {
                                    selection = if (entry.id in selection) selection - entry.id else selection + entry.id
                                }
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp, 8.dp, 16.dp, 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (snapshot.encrypted && filtered.isNotEmpty()) {
                            val last = settings.lastBackupAt
                            val days = if (last == 0L) null else ((now - last) / 86_400_000L)
                            if (days == null || days >= 30L) {
                                item(key = "backup-hint") {
                                    Card(
                                        onClick = onOpenSettings,
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(14.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                Icons.Filled.Info,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    if (days == null) "还没有导出过加密备份" else "已经 $days 天没导出备份了",
                                                    style = MaterialTheme.typography.labelLarge
                                                )
                                                Text(
                                                    "换手机或误删后只能靠备份恢复，去设置里导出一份吧。",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        items(filtered, key = { it.id }) { entry ->
                            androidx.compose.foundation.layout.Box(
                                modifier = Modifier.animateItem()
                            ) {
                            EntryRow(
                                entry = entry,
                                code = codes[entry.id] ?: "------",
                                now = now,
                                grouping = settings.codeGrouping,
                                showProgress = settings.showProgress,
                                showAccount = settings.showAccount,
                                compact = settings.viewMode == ViewMode.COMPACT,
                                masked = settings.tapToReveal && revealedId != entry.id,
                                onClick = {
                                    if (selection.isNotEmpty()) {
                                        selection = if (entry.id in selection) selection - entry.id else selection + entry.id
                                    } else if (settings.tapToReveal && revealedId != entry.id) {
                                        revealedId = entry.id
                                        revealedAt = System.currentTimeMillis()
                                    } else if (settings.copyOnTap) {
                                        copy(entry)
                                    }
                                },
                                onCopy = { copy(entry) },
                                onLongClick = {
                                    selection = if (entry.id in selection) selection - entry.id else selection + entry.id
                                },
                                onEdit = { onEditEntry(entry.id) },
                                onFavorite = { VaultStore.toggleFavorite(entry.id) },
                                onIncrement = { VaultStore.incrementCounter(entry.id) },
                                onMoveUp = { VaultStore.move(entry.id, -1) },
                                onMoveDown = { VaultStore.move(entry.id, 1) },
                                onDelete = { deleteTarget = entry },
                                onShowQr = { qrTarget = entry }
                            )
                            }
                        }
                    }
                }
            }
        }
    }

    // Tap-to-reveal auto hides after 10 seconds.
    LaunchedEffect(revealedId, revealedAt) {
        if (revealedId != null) {
            val current = revealedId
            delay(10_000)
            if (revealedId == current) revealedId = null
        }
    }

    if (showBatchDelete) {
        AlertDialog(
            onDismissRequest = { showBatchDelete = false },
            title = { Text("删除所选账户") },
            text = { Text("将删除 ${selection.size} 个账户，删除后只能通过备份恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    VaultStore.deleteMany(selection)
                    selection = emptySet()
                    showBatchDelete = false
                    scope.launch { snackbar.showSnackbar(msg("已删除")) }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showBatchDelete = false }) { Text("取消") } }
        )
    }

    if (showGroupPicker) {
        AlertDialog(
            onDismissRequest = { showGroupPicker = false },
            title = { Text("移动到分组") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    GroupPickerRow("未分组") {
                        VaultStore.setGroupMany(selection, null)
                        selection = emptySet(); showGroupPicker = false
                    }
                    snapshot.groups.forEach { group ->
                        GroupPickerRow(group.name) {
                            VaultStore.setGroupMany(selection, group.id)
                            selection = emptySet(); showGroupPicker = false
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (importDialog) {
        ImportDialog(
            onDismiss = { importDialog = false },
            onImport = { text ->
                importDialog = false
                scope.launch {
                    val parsed = withContext(Dispatchers.Default) {
                        runCatching { ImportParser.parseText(text) }.getOrDefault(emptyList())
                    }
                    if (parsed.isEmpty()) {
                        snackbar.showSnackbar(msg("没有解析到有效的 otpauth 数据"))
                    } else {
                        VaultStore.addAll(parsed)
                        snackbar.showSnackbar(msg("已导入 ${parsed.size} 个账户"))
                    }
                }
            }
        )
    }

    qrTarget?.let { target ->
        QrCodeDialog(entry = target, onDismiss = { qrTarget = null })
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除账户") },
            text = { Text("确定要删除「${target.displayName}」吗？删除后只能通过备份恢复。") },
            confirmButton = {
                TextButton(onClick = {
                    VaultStore.delete(target.id)
                    deleteTarget = null
                    scope.launch { snackbar.showSnackbar(msg("已删除")) }
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("取消") } }
        )
    }
}

@Composable
fun Countdown(progress: Float, remaining: Int, size: Dp = 30.dp) {
    val color = if (remaining <= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = 3.dp.toPx()
            val radius = (this.size.minDimension - stroke) / 2f
            drawCircle(color = track, radius = radius, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            drawArc(
                color = color,
                startAngle = -90f,
                sweepAngle = 360f * progress.coerceIn(0f, 1f),
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
            )
        }
        Text(text = remaining.toString(), fontSize = 11.sp, color = color)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: OtpEntry,
    code: String,
    now: Long,
    grouping: Int,
    showProgress: Boolean,
    showAccount: Boolean,
    compact: Boolean,
    masked: Boolean,
    onClick: () -> Unit,
    onCopy: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onFavorite: () -> Unit,
    onIncrement: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
    onShowQr: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val remaining = entry.remainingSeconds(now)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        )
    ) {
        Column {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EntryAvatar(entry)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            entry.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entry.favorite) {
                            Spacer(Modifier.width(4.dp))
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    if (showAccount && entry.subtitle.isNotBlank()) {
                        Text(
                            entry.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        when (entry.type) {
                            OtpType.HOTP -> "HOTP · 计数器 ${entry.counter}"
                            OtpType.STEAM -> "Steam Guard"
                            OtpType.YANDEX -> "Yandex.Key"
                            OtpType.MOTP -> "mOTP · ${entry.periodSeconds()} 秒"
                            OtpType.TOTP -> "TOTP · ${entry.algorithm.id} · ${entry.digits} 位 / ${entry.periodSeconds()} 秒"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                        maxLines = 1
                    )
                    if (entry.tags.isNotEmpty()) {
                        Text(
                            text = entry.tags.joinToString("  ") { "#$it" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                val codeColor by animateColorAsState(
                    targetValue = if (remaining <= 5) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurface,
                    animationSpec = tween(260),
                    label = "codeColor"
                )
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CodeText(
                        code = if (masked) maskCode(code) else code,
                        grouping = grouping,
                        fontSize = if (compact) 22 else 26,
                        color = codeColor
                    )
                    if (entry.type != OtpType.HOTP) {
                        Text(
                            text = "${remaining}s",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (remaining <= 5) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Box {
                    IconButton(onClick = { expanded = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = msg("更多"))
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        DropdownMenuItem(
                            text = { Text("复制验证码") },
                            leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                            onClick = { expanded = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text("生成二维码 / 链接") },
                            leadingIcon = { Icon(Icons.Filled.QrCodeScanner, contentDescription = null) },
                            onClick = { expanded = false; onShowQr() }
                        )
                        DropdownMenuItem(
                            text = { Text("编辑") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = { expanded = false; onEdit() }
                        )
                        DropdownMenuItem(
                            text = { Text(if (entry.favorite) "取消收藏" else "收藏") },
                            leadingIcon = {
                                Icon(
                                    if (entry.favorite) Icons.Filled.StarBorder else Icons.Filled.Star,
                                    contentDescription = null
                                )
                            },
                            onClick = { expanded = false; onFavorite() }
                        )
                        if (entry.type == OtpType.HOTP) {
                            DropdownMenuItem(
                                text = { Text("递增计数器") },
                                onClick = { expanded = false; onIncrement() }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("上移") },
                            leadingIcon = { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = null) },
                            onClick = { expanded = false; onMoveUp() }
                        )
                        DropdownMenuItem(
                            text = { Text("下移") },
                            leadingIcon = { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = null) },
                            onClick = { expanded = false; onMoveDown() }
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            onClick = { expanded = false; onDelete() }
                        )
                    }
                }
            }
            if (showProgress && entry.type != OtpType.HOTP) {
                Column(modifier = Modifier.padding(bottom = 8.dp)) {
                    CodeProgressBar(progress = entry.progress(now), remaining = remaining)
                }
            }
        }
    }
}

/** Full-width bar under every entry: 100% -> 0%, turning red in the last 5 seconds. */
@Composable
fun CodeProgressBar(progress: Float, remaining: Int) {
    val color by animateColorAsState(
        targetValue = if (remaining <= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
        animationSpec = tween(260),
        label = "barColor"
    )
    val fraction by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(220, easing = androidx.compose.animation.core.LinearEasing),
        label = "barFraction"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(color)
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryTile(
    entry: OtpEntry,
    code: String,
    now: Long,
    grouping: Int,
    masked: Boolean,
    onCopy: () -> Unit,
    onLongClick: () -> Unit
) {
    val remaining = entry.remainingSeconds(now)
    val tileColor by animateColorAsState(
        targetValue = if (remaining <= 5) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        animationSpec = tween(260),
        label = "tileColor"
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onCopy, onLongClick = onLongClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EntryAvatar(entry, size = 28.dp)
                Text(
                    entry.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            CodeText(
                code = if (masked) maskCode(code) else code,
                grouping = grouping,
                fontSize = 22,
                color = tileColor
            )
            if (entry.type != OtpType.HOTP) {
                CodeProgressBar(progress = entry.progress(now), remaining = entry.remainingSeconds(now))
            }
        }
    }
}

@Composable
private fun ImportDialog(onDismiss: () -> Unit, onImport: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("文本导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "粘贴 otpauth:// 链接、otpauth-migration:// 迁移二维码内容，或每行一个链接。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("otpauth://totp/…") }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(text) }, enabled = text.isNotBlank()) { Text("导入") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

@Composable
private fun GroupPickerRow(title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 14.dp, horizontal = 4.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
