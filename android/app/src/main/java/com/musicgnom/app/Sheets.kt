package com.musicgnom.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.UUID
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun UpdateRow(m: PlayerModel) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (p.glass) p.ink else p.surfaceDark)
            .then(
                if (p.glass) Modifier.background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.16f), Color.Transparent)))
                else Modifier
            )
            .border(1.dp, if (p.glass) Color.White.copy(0.28f) else p.borderSoft, shape)
            .padding(start = 14.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Обновление GnomMusic", color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(m.updateText, color = p.textMuted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        GnomPrimaryButton(
            text = when {
                m.updateBusy -> "Отмена"
                m.update.optBoolean("ready") -> "Установить"
                else -> "Обновить"
            },
            onClick = { m.install() },
            minHeight = 38.dp,
            radius = 12.dp,
        )
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable {
                    m.prefs.edit().putLong("later" + m.update.text("version"), System.currentTimeMillis() + 86400000).apply()
                    m.updateVisible = false
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("×", color = p.textMuted, fontSize = 22.sp)
        }
    }
}

@Composable
private fun SectionHeader(title: String, first: Boolean = false) {
    val p = LocalPalette.current
    Text(
        title,
        color = p.textMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = if (first) 0.dp else 14.dp, bottom = 6.dp, start = 2.dp),
    )
}

@Composable
private fun SheetDivider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.09f)))
}

@Composable
private fun SettingRow15(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    subtitle: String = "",
    help: String = "",
    icon: ImageVector? = null,
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = p.accent, modifier = Modifier.size(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = p.textLight, fontSize = 14.sp, lineHeight = 18.sp)
            if (subtitle.isNotBlank()) {
                Text(subtitle, color = p.textMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (help.isNotBlank()) HelpButton(title, help)
        GnomSwitch(checked, onCheckedChange)
    }
}

@Composable
private fun HelpButton(title: String, help: String) {
    val p = LocalPalette.current
    var showHelp by remember(title) { mutableStateOf(false) }
    Box {
        IconButton(onClick = { showHelp = true }, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Default.Info, "Подсказка • $title", tint = p.accent, modifier = Modifier.size(19.dp))
        }
        DropdownMenu(
            expanded = showHelp,
            onDismissRequest = { showHelp = false },
            modifier = Modifier.widthIn(max = 284.dp),
            shape = RoundedCornerShape(18.dp),
            containerColor = p.surface.copy(alpha = 1f),
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text(title, color = p.accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text(help, color = p.textLight, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

@Composable
private fun LibraryActionRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    compact: Boolean = false,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = if (compact) 6.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (!compact && subtitle.isNotBlank()) {
                Text(subtitle, color = p.textMuted, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (compact) HelpButton(title, subtitle)
        else Icon(Icons.Default.KeyboardArrowRight, null, tint = p.textDim, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GnomTextInput(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 4,
    imeAction: ImeAction = ImeAction.Default,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onImeAction: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalPalette.current
    Row(
        modifier
            .fillMaxWidth()
            .sheetGroupSurface(p, 14.dp)
            .padding(horizontal = 12.dp, vertical = if (singleLine) 12.dp else 10.dp),
        verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (leading != null) leading()
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(placeholder, color = p.textDim, fontSize = 14.5.sp, lineHeight = 20.sp)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                maxLines = maxLines,
                keyboardOptions = KeyboardOptions(imeAction = imeAction, keyboardType = keyboardType),
                keyboardActions = KeyboardActions(
                    onSearch = { onImeAction?.invoke() },
                    onDone = { onImeAction?.invoke() },
                ),
                visualTransformation = visualTransformation,
                textStyle = TextStyle(color = p.textLight, fontSize = 14.5.sp, lineHeight = 20.sp),
                cursorBrush = SolidColor(p.accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (trailing != null) trailing()
    }
}

@Composable
internal fun Sheets(m: PlayerModel) {
    val p = LocalPalette.current
    val page = m.sheet
    val settingsPage = page == "settings" || page == "folders"
    // Keep the section only while navigating inside this settings dialog.
    var section by remember(settingsPage) { mutableStateOf<SettingsSection?>(null) }
    val close = {
        section = null
        m.sheet = ""
    }
    val active = section.takeIf { page == "settings" }
    val back = {
        when {
            active != null -> section = null
            page == "folders" -> m.sheet = m.mp3.returnTo
            page == "covers" -> m.sheet = "track"
            else -> close()
        }
    }
    var coverTarget by remember { mutableStateOf<Song?>(null) }
    val isTopAligned = page == "search" || page == "net" || page == "covers"
    val isMusicDialog = settingsPage || page == "add" || page == "stats"

    Dialog(
        onDismissRequest = back,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Settings have their own opaque panel. Avoid stacking the window dim and the scrim.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        DisposableEffect(window, settingsPage) {
            val oldDim = window?.attributes?.dimAmount
            if (settingsPage) window?.setDimAmount(0f)
            onDispose { if (settingsPage && oldDim != null) window?.setDimAmount(oldDim) }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(if (settingsPage) Color.Transparent else if (p.glass) Color(0x7802050C) else Color(0x99080B0F))
                .clickable(onClick = close)
                .safeDrawingPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 14.dp),
            contentAlignment = if (isTopAligned) Alignment.TopCenter else Alignment.Center,
        ) {
            val roll = remember(settingsPage) { SettingsRoll() }
            SheetPages(page, active, settingsPage, back, roll) { visible, scroll ->
                val page = visible.page
                val active = visible.section
                // Header
                val customHeader = page == "mix"
                if (!customHeader) {
                    val title = when (page) {
                        "settings" -> active?.title ?: "Настройки"
                        "folders" -> "Папки для MP3"
                        "stats" -> "Статистика"
                        "eq" -> "Эквалайзер"
                        "add" -> "Новый плейлист"
                        "search" -> "Поиск треков"
                        "net" -> "Поиск музыки в сети"
                        "terms" -> "Соглашение"
                        "track" -> "Действия с треком"
                        "covers" -> "Выбор обложки"
                        else -> "GnomMusic"
                    }
                    if (settingsPage) {
                        Box(Modifier.align(Alignment.CenterHorizontally).size(160.dp, 48.dp)
                            .then(roll.handle(close)), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(settingsHandleWidth, 4.dp).background(Color.White.copy(alpha = .9f), CircleShape))
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .onSizeChanged { visible.headerHeight.intValue = it.height }
                            .padding(
                                start = if (active != null || page == "folders") 4.dp else if (isMusicDialog) 20.dp else 16.dp,
                                end = 14.dp,
                                top = if (isMusicDialog) 14.dp else 14.dp,
                                bottom = if (isMusicDialog) 12.dp else 8.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (active != null || page == "folders") {
                            IconButton(onClick = back) {
                                Icon(Icons.Default.KeyboardArrowLeft, "Назад", tint = p.accent)
                            }
                        }
                        Text(
                            title,
                            Modifier.weight(1f),
                            color = if (isMusicDialog) p.textLight else p.accent,
                            fontSize = if (isMusicDialog) 22.sp else 18.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        GnomCloseButton(close, size = if (isMusicDialog) 38.dp else 32.dp)
                    }
                    if (isMusicDialog) SheetDivider()
                }

                if (m.sharingRate != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent)
                    Text("Готовим аудио · ${m.sharingRate}×", color = p.accent, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                }
                if (m.progress.isNotBlank()) {
                    Text(
                        m.progress,
                        color = p.accent,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }

                key(page, m.mixId) {
                    when (page) {
                        "search" -> SearchSheet(m)
                        "mix" -> MixSheet(m)
                        "net" -> InternetSheet(m)
                        else -> Column(
                            Modifier
                                .verticalScroll(scroll)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when (page) {
                                "terms" -> CompositionLocalProvider(LocalContentColor provides p.textLight) { FullTerms() }
                                "settings" -> SettingsSheet(m, active) { section = it }
                                "folders" -> Mp3FolderSettings(m)
                                "stats" -> ListeningStatsSheet(m)
                                "eq" -> EqualizerSheet(m)
                                "add" -> AddSheet(m)
                                "track" -> TrackActionsSheet(m) {
                                    coverTarget = it
                                    m.sheet = "covers"
                                }
                                "covers" -> coverTarget?.let { CoverPicker(m, it) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCoverBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(java.util.Locale.US, "%.1f МБ", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${(bytes / 1024L).coerceAtLeast(1L)} КБ"
    bytes > 0L -> "$bytes Б"
    else -> "0 КБ"
}

internal fun formatDuration(seconds: Double): String {
    val total = seconds.roundToInt().coerceAtLeast(0)
    return "${total / 60}:${(total % 60).toString().padStart(2, '0')}"
}

@Composable
private fun TrackRow15(
    m: PlayerModel,
    song: Song,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
    listens: Int? = null,
) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .sheetGroupSurface(p, 14.dp, highlighted = isCurrent)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = if (onRemove != null) 6.dp else 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val bitmap by cover(m, song)
        Box(
            Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(p.well),
            contentAlignment = Alignment.Center,
        ) {
            if (bitmap != null && !m.options.optBoolean("noCovers")) {
                Image(bitmap!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                VinylDiscBadge(Modifier.size(30.dp))
            }
        }

        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                song.title,
                color = if (isCurrent) p.accent else p.textLight,
                fontSize = 13.5.sp,
                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (song.seconds > 0) {
                Text(formatDuration(song.seconds), color = p.textDim, fontSize = 11.5.sp)
            }
        }

        if (listens != null) {
            Text("▶ $listens", color = p.accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        if (onRemove != null) {
            Box(
                Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0x38A82924))
                    .clickable(onClick = onRemove),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = Color(0xFFFFB8B3), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ColumnScope.SearchSheet(m: PlayerModel) {
    val p = LocalPalette.current
    var query by remember { mutableStateOf("") }
    val tracks = m.lib.songs
    val queue = query.isBlank() && m.shuffled
    val visible = if (queue) m.feed else if (query.isBlank()) tracks else produceState(emptyList<Song>(), tracks, query) {
        value = withContext(Dispatchers.Default) {
            Engine.search(query).map { tracks.getOrNull(it) }.filterNotNull()
        }
    }.value

    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).padding(bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        GnomTextInput(
            value = query,
            onValueChange = { query = it },
            placeholder = "Название трека или исполнитель...",
            leading = { IconSearch15(p.textDim, Modifier.size(18.dp)) },
            trailing = if (query.isNotEmpty()) {
                {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.12f))
                            .clickable { query = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("✕", color = p.textLight, fontSize = 11.sp)
                    }
                }
            } else null,
        )

        GnomGhostButton(
            text = "Поиск и скачивание в интернете",
            onClick = {
                m.catalog.query = query
                m.sheet = "net"
                if (query.isNotBlank()) m.catalog.search()
            },
            modifier = Modifier.fillMaxWidth(),
            minHeight = 38.dp,
            accentText = true,
        )

        Text(if (queue) "Очередь · ${visible.size}" else "${visible.size} треков", color = p.textMuted, fontSize = 12.sp)

        if (visible.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.surfaceSubtle).padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("Ничего не найдено", color = p.textMuted, fontSize = 13.sp)
            }
        } else {
            val start = if (queue) m.index else 0
            LazyColumn(
                Modifier.weight(1f, fill = false).heightIn(max = 420.dp),
                state = key(queue) { androidx.compose.foundation.lazy.rememberLazyListState(start) },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(visible, key = { it.id }) { song ->
                    TrackRow15(m, song, isCurrent = m.song?.id == song.id,
                        onClick = { m.select(if (queue) m.lib.selected else "", song) })
                }
            }
        }
    }
}

@Composable
private fun mixCoverPicker(m: PlayerModel, id: String) =
    rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) m.job {
            val encoded = withContext(Dispatchers.IO) { encodeArt(m.host.contentResolver, uri) }
            m.changeMixArt(id, encoded)
            m.toast("Обложка сохранена")
        }
    }

@Composable
private fun ColumnScope.MixSheet(m: PlayerModel) {
    val p = LocalPalette.current
    val mix = m.currentMix ?: return
    val ranked = mix.id == FREQUENT
    val isBuiltIn = ranked || mix.id == LIKES || mix.id == DOWNLOADS
    var confirmDelete by remember(mix.id) { mutableStateOf(false) }

    LaunchedEffect(confirmDelete) {
        if (confirmDelete) {
            delay(3000)
            confirmDelete = false
        }
    }

    var name by remember(mix.id) { mutableStateOf(mix.name) }
    val selectedKeys = remember(mix.id) { mutableStateListOf<String>() }

    val songs = playlistRows(m, mix)
    val art by produceState<ImageBitmap?>(null, mix.art) {
        value = withContext(Dispatchers.Default) { mixThumbnail(mix.art) }
    }
    val picker = mixCoverPicker(m, mix.id)

    LazyColumn(
        Modifier.weight(1f, fill = false).fillMaxWidth().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clickable(onClickLabel = "Выбрать обложку") { picker.launch("image/*") }
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.accent.copy(alpha = 0.14f))
                            .border(1.5.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (art != null) Image(art!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else if (ranked) FrequentGraph(p.accent, Modifier.size(22.dp))
                        else if (mix.id == LIKES) Icon(Icons.Default.Favorite, null, tint = p.accent, modifier = Modifier.size(22.dp))
                        else VinylDiscBadge(Modifier.size(34.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(mix.name, Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, velocity = 28.dp),
                            color = p.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        Text("Треков: ${songs.size}", color = p.textMuted, fontSize = 12.sp)
                    }
                    GnomCloseButton({ m.sheet = "" }, size = 32.dp)
                }

                if (!ranked) GnomGhostButton("Добавить с телефона", { m.pickForPlaylist(mix.id) },
                    modifier = Modifier.fillMaxWidth(), minHeight = 48.dp)
                if (!isBuiltIn) {
                    Text("Название плейлиста", color = p.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        GnomTextInput(
                            value = name,
                            onValueChange = { name = it.take(40) },
                            placeholder = "Название",
                            modifier = Modifier.weight(1f),
                        )
                        GnomPrimaryButton(
                            text = "OK",
                            onClick = { if (name.isNotBlank()) m.editMix(mix.copy(name = name.trim())) },
                            enabled = name.isNotBlank() && name.trim() != mix.name,
                        )
                    }
                }

                // Cover section
                Text("Обложка плейлиста", color = p.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GnomPrimaryButton(
                        text = "Выбрать обложку",
                        onClick = { picker.launch("image/*") },
                        modifier = Modifier.weight(1f),
                    )
                    GnomGhostButton(
                        text = "Сбросить",
                        onClick = { m.changeMixArt(mix.id, "") },
                        enabled = mix.art.isNotBlank(),
                    )
                }

                if (ranked) GnomGhostButton("Статистика прослушивания", { m.sheet = "stats" }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GnomPrimaryButton(
                        text = "▶ Слушать",
                        onClick = { m.select(mix.id, if (m.shuffled) null else songs.firstOrNull()) },
                        enabled = songs.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        minHeight = 40.dp,
                    )
                    if (m.lib.selected == mix.id) {
                        GnomGhostButton(
                            text = "Все треки",
                            onClick = { m.showAllTracks() },
                            minHeight = 40.dp,
                        )
                    }
                }
                if (!isBuiltIn) {
                    GnomDangerButton(
                        text = if (confirmDelete) "Подтвердить удаление" else "Удалить плейлист",
                        onClick = {
                            if (confirmDelete) {
                                m.editMix(mix, remove = true)
                                m.sheet = ""
                            } else {
                                confirmDelete = true
                            }
                        },
                        confirming = confirmDelete,
                        modifier = Modifier.fillMaxWidth(),
                        minHeight = 40.dp,
                    )
                }

                SheetDivider()

                if (!ranked) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Удалить лишние треки", color = p.textMuted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (songs.isNotEmpty()) {
                        val allSelected = selectedKeys.size == songs.size
                        GnomGhostButton(
                            text = if (allSelected) "Снять все" else "Выбрать все",
                            onClick = {
                                if (allSelected) selectedKeys.clear()
                                else {
                                    selectedKeys.clear()
                                    selectedKeys.addAll(songs.map { it.key })
                                }
                            },
                            minHeight = 30.dp,
                            radius = 10.dp,
                        )
                    }
                }
            }
        }

        if (songs.isEmpty()) {
            item { Text(if (ranked) "Здесь появятся треки, которые вы слушали не меньше ${ListenTimer.THRESHOLD_MS / 1000} секунд."
                else "В плейлисте нет треков", color = p.textMuted, fontSize = 12.5.sp) }
        }
        items(songs, key = { it.id }) { song ->
            if (ranked) {
                TrackRow15(m, song, isCurrent = m.song?.id == song.id,
                    onClick = { m.select(mix.id, song) }, listens = m.listens[song.id])
                return@items
            }
            val checked = song.key in selectedKeys
            val rowShape = RoundedCornerShape(12.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(rowShape)
                    .background(if (checked) Color(0x3DA82924) else if (p.glass) Color.White.copy(0.06f) else p.well)
                    .border(1.dp, if (checked) Color(0xFFFF8E88) else p.borderSoft, rowShape)
                    .clickable {
                        if (checked) selectedKeys.remove(song.key) else selectedKeys.add(song.key)
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    Modifier
                        .size(22.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (checked) Color(0xFFD6453F) else p.pillDark)
                        .border(1.8.dp, if (checked) Color(0xFFFF8E88) else p.accent.copy(0.55f), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(song.title, color = p.textLight, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (song.seconds > 0) {
                        Text(formatDuration(song.seconds), color = p.textDim, fontSize = 11.sp)
                    }
                }
            }
        }
    }

    if (selectedKeys.isNotEmpty()) {
        SheetDivider()
        GnomDangerButton(
            text = "Убрать из плейлиста (${selectedKeys.size})",
            onClick = {
                m.removeKeysFromMix(mix, selectedKeys.toSet())
                selectedKeys.clear()
            },
            confirming = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun AddSheet(m: PlayerModel) {
    val p = LocalPalette.current
    var name by remember { mutableStateOf("") }
    var include by remember { mutableStateOf(m.song != null) }
    var art by remember { mutableStateOf("") }
    var loadingCover by remember { mutableStateOf(false) }
    val artBitmap by produceState<ImageBitmap?>(null, art) {
        value = withContext(Dispatchers.Default) { mixThumbnail(art) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            loadingCover = true
            m.job {
                try { art = withContext(Dispatchers.IO) { encodeArt(m.host.contentResolver, uri) } }
                finally { loadingCover = false }
            }
        }
    }

    // Vinyl Sleeve Cover Stage (exact v1.5 .cover-stage with vinyl peeking out to the right!)
    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    Brush.radialGradient(
                        listOf(p.accent.copy(alpha = 0.14f), Color.Transparent),
                        center = center,
                        radius = size.minDimension * 0.9f,
                    )
                )
            }
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .width(140.dp)
                .height(100.dp)
                .clickable { picker.launch("image/*") },
            contentAlignment = Alignment.CenterStart,
        ) {
            // Peeking vinyl disc on the right
            VinylDiscBadge(
                Modifier
                    .align(Alignment.CenterEnd)
                    .size(92.dp)
            )
            // Square album sleeve on the left
            Box(
                Modifier
                    .size(96.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (p.glass) p.ink.copy(0.88f) else p.well)
                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (artBitmap != null) {
                    Image(artBitmap!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    Icon(Icons.Default.Add, null, tint = p.textDim, modifier = Modifier.size(28.dp))
                }
            }
            // Accent edit badge at bottom-right of sleeve
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .offset(x = 68.dp, y = 4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(p.accent)
                    .border(2.5.dp, if (p.glass) p.ink else p.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Edit, "Выбрать обложку", tint = p.pillDark, modifier = Modifier.size(16.dp))
            }
        }

        if (art.isNotBlank()) {
            Text(
                "Сбросить обложку",
                color = p.textMuted,
                fontSize = 12.sp,
                modifier = Modifier.clickable { art = "" }.padding(4.dp),
            )
        }
    }

    // Name input with 0 / 40 counter
    GnomTextInput(
        value = name,
        onValueChange = { name = it.take(40) },
        placeholder = "Название плейлиста",
        trailing = {
            Text("${name.length} / 40", color = p.textDim, fontSize = 12.sp)
        },
    )

    if (m.song != null) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            SettingRow15(
                title = "Добавить текущий трек",
                subtitle = m.song?.title.orEmpty(),
                checked = include,
                onCheckedChange = { include = it },
                icon = Icons.Default.PlayArrow,
            )
        }
    }

    GnomPrimaryButton(
        text = "Создать плейлист",
        onClick = {
            m.editMix(Mix(UUID.randomUUID().toString(), name.trim(), if (include) listOfNotNull(m.song?.key) else emptyList(), art))
            m.sheet = ""
        },
        enabled = name.isNotBlank() && !loadingCover,
        modifier = Modifier.fillMaxWidth(),
        minHeight = 48.dp,
        radius = 15.dp,
    )

    SectionHeader("Музыка")
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        LibraryActionRow("Выбрать файлы", "MP3, WAV, OGG и другие форматы", Icons.Default.Add) {
            m.job {
                val res = call(action = m.host.files::pickAudioFiles)
                m.importTracks(res)
                m.sheet = ""
            }
        }
        SheetDivider()
        LibraryActionRow("Папки и поиск MP3", "Выбрать папки или искать на всём телефоне", Icons.Default.Search) {
            m.mp3.open()
        }
        SheetDivider()
        LibraryActionRow("Поиск музыки в сети", "Треки, ремиксы и прослушивание", Icons.Default.Search) {
            m.sheet = "net"
        }
        if (m.song != null) {
            SheetDivider()
            LibraryActionRow("Отправить в Telegram", "Текущий трек · ${m.speed}× · без текстовой подписи", Icons.Default.Share) {
                share(m, "telegram")
            }
        }
    }

    if (m.selected != null) {
        GnomGhostButton(
            text = "Показать все треки",
            onClick = { m.showAllTracks() },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun share(m: PlayerModel, target: String = "share") {
    val s = m.song ?: return
    if (m.sharingRate != null) return
    val rate = m.speed
    m.job {
        m.sharingRate = rate
        try {
            call(json("path" to s.path, "contentUri" to s.uri, "playbackRate" to rate, "target" to target,
                "trackId" to s.id, "title" to s.title),
                m.host.files::shareTrack)
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: IllegalStateException) {
            m.toast("Не удалось отправить трек. Проверьте доступ к файлу и свободное место")
        } finally {
            m.sharingRate = null
        }
    }
}

@Composable
private fun CoverPicker(m: PlayerModel, song: Song) {
    val p = LocalPalette.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf(cleanCoverTitle(song.title)) }
    var submitted by remember { mutableStateOf("") }
    var request by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val previews = remember { mutableStateListOf<Pair<CoverOption, android.graphics.Bitmap>>() }
    val slots = remember { Semaphore(2) }
    val search = {
        if (!saving && text.trim().length >= 2) {
            focus.clearFocus()
            submitted = text.trim()
            request++
        }
    }

    LaunchedEffect(request) {
        busy = true
        previews.clear()
        status = ""
        val query = if (request == 0) {
            val initial = m.covers.query(song)
            if (text == cleanCoverTitle(song.title)) text = initial.text
            submitted = initial.text
            initial
        } else coverQuery(submitted, song.seconds)
        val found = m.catalog.coverOptions(query, manual = true)
        // Keep ranking stable while images arrive. Never offer an unverified URL for saving.
        coroutineScope {
            val pending = found.options.map { option ->
                async { slots.withPermit { listOf(option).firstUsable(m.covers::download) } }
            }
            for ((i, task) in pending.withIndex()) {
                task.await()?.let { previews.add(found.options[i] to it) }
            }
        }
        if (previews.isEmpty()) status = when {
            !found.complete -> "Не удалось связаться с каталогами. Проверьте интернет и повторите поиск."
            found.options.isNotEmpty() -> "Не удалось загрузить обложки. Попробуйте ещё раз."
            else -> "Обложек нет. Уточните исполнителя или название трека."
        }
        busy = false
    }

    Text(song.title, color = p.textLight, fontWeight = FontWeight.SemiBold, maxLines = 2,
        overflow = TextOverflow.Ellipsis)
    GnomTextInput(text, { text = it.take(160) }, "Исполнитель и название",
        imeAction = ImeAction.Search, onImeAction = search)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        GnomGhostButton("Назад", { m.sheet = "track" }, Modifier.weight(1f), enabled = !saving)
        GnomPrimaryButton("Найти", search, Modifier.weight(1f),
            enabled = !saving && text.trim().length >= 2 && (!busy || submitted != text.trim()))
    }
    if (busy || saving) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent)
    if (status.isNotEmpty()) Text(status, color = p.textDim, fontSize = 14.sp)
    if (previews.isNotEmpty()) Text("Нажмите на обложку, чтобы сохранить её для этого трека.",
        color = p.textDim, fontSize = 13.sp)
    for ((option, bitmap) in previews) {
        Row(
            Modifier.fillMaxWidth().sheetGroupSurface(p).clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !saving, role = Role.Button, onClickLabel = "Установить обложку") {
                    if (saving) return@clickable
                    saving = true
                    m.job {
                        try {
                            val ok = withContext(Dispatchers.IO) { m.host.covers.saveChosenBitmap(song.id, bitmap) }
                            if (ok) {
                                if (m.options.optBoolean("noCovers")) m.set("noCovers", false)
                                coverChanged(song)
                                m.refreshCoverCacheStats()
                                m.toast("Обложка сохранена")
                                if (scope.isActive) m.sheet = ""
                            } else m.toast("Не удалось сохранить обложку")
                        } finally {
                            saving = false
                        }
                    }
                }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(bitmap.asImageBitmap(), null, Modifier.size(82.dp).clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop)
            Column(Modifier.weight(1f)) {
                Text(option.title, fontWeight = FontWeight.SemiBold, color = p.textLight,
                    fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(option.artist, color = p.accent, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val duration = if (option.seconds > 0) formatDuration(option.seconds) else ""
                Text(listOf(option.album, duration).filter { it.isNotBlank() }.joinToString(" · "),
                    color = p.textDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun TrackActionsSheet(m: PlayerModel, chooseCover: (Song) -> Unit) {
    val p = LocalPalette.current
    val song = m.song ?: return
    val latestSong by rememberUpdatedState(song)
    var name by remember(song.id) { mutableStateOf(song.title) }
    var confirm by remember(song.id) { mutableStateOf(false) }
    var pickTarget by remember { mutableStateOf<Song?>(null) }
    val currentArt by cover(m, song)
    val lyrics = lyricsFor(m, song)
    var lyricsTarget by remember { mutableStateOf<Song?>(null) }
    var pickingTranslation by remember { mutableStateOf(false) }
    val lyricsPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = lyricsTarget
        val translation = pickingTranslation
        pickingTranslation = false
        lyricsTarget = null
        if (uri != null && target != null) m.job {
            withContext(Dispatchers.IO) {
                val text = m.host.contentResolver.openInputStream(uri)?.use { it.readLyricsText() }
                    ?: error("Не удалось открыть файл LRC")
                val parsed = parseLyrics(text)
                require(parsed.isNotEmpty()) { "Выберите LRC с временными метками вида [00:12.50]" }
                if (translation) require(lyrics.withRussian(parsed).any { it.translation != null }) {
                    "Проверьте русский текст и совпадение временных меток"
                }
                val file = if (translation) translationFile(m.host.filesDir, target.id)
                    else lyricsFile(m.host.filesDir, target.id)
                val encoded = text.toByteArray()
                require(encoded.size <= MAX_LRC_BYTES) { "Размер текста в UTF-8 превышает 256 КБ" }
                file.parentFile?.mkdirs()
                val atomic = android.util.AtomicFile(file)
                val out = atomic.startWrite()
                try {
                    out.write(encoded)
                    atomic.finishWrite(out)
                } catch (e: Exception) {
                    atomic.failWrite(out)
                    throw e
                }
            }
            m.lyricsRevision++
            m.set("karaoke", true)
            m.sheet = ""
            m.toast(if (translation) "Перевод добавлен" else "Текст добавлен · ${target.title}")
        }
    }

    val coverPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pickTarget ?: latestSong
        pickTarget = null
        if (uri != null) {
            m.job {
                val result = call(
                    json("key" to target.id, "title" to target.title, "uri" to uri.toString()),
                    m.host.covers::saveCustomCover,
                )
                if (result.text("path").isNotBlank()) {
                    if (m.options.optBoolean("noCovers")) m.set("noCovers", false)
                    coverChanged(target)
                    m.toast("Своя обложка установлена")
                    m.sheet = ""
                } else {
                    m.toast("Не удалось сохранить обложку")
                }
            }
        }
    }
    val openGalleryCover = {
        pickTarget = song
        coverPicker.launch("image/*")
    }

    // Track cover preview + quick gallery picker header
    Row(
        Modifier
            .fillMaxWidth()
            .sheetGroupSurface(p, 18.dp)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(72.dp)
                .clickable { openGalleryCover() },
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (p.glass) p.ink.copy(0.88f) else p.well)
                    .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (currentArt != null) {
                    Image(currentArt!!, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } else {
                    VinylDiscBadge(Modifier.size(54.dp))
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(p.accent)
                    .border(2.dp, if (p.glass) p.ink else p.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Edit, "Выбрать обложку", tint = p.pillDark, modifier = Modifier.size(13.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "Обложка трека",
                color = p.textLight,
                fontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        HelpButton("Обложка трека", "Нажмите на обложку, чтобы выбрать картинку из галереи.")
    }

    Text("Новое название трека", color = p.textSoft, fontSize = 13.sp)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        GnomTextInput(
            value = name,
            onValueChange = { name = it.take(80) },
            placeholder = "Исполнитель - Название",
            modifier = Modifier.weight(1f),
        )
        GnomPrimaryButton(
            text = "Сохранить",
            onClick = {
                m.rename(song, name)
                m.sheet = ""
            },
            enabled = name.isNotBlank(),
        )
    }

    SheetDivider()

    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        if (lyrics.isNotEmpty()) {
            val enabled = m.options.optBoolean("karaoke")
            LibraryActionRow(if (enabled) "Вернуть обложку" else "Включить караоке",
                if (enabled) "Скрыть текст" else "Подсветка слов во время воспроизведения",
                Icons.Default.PlayArrow, compact = true) {
                m.set("karaoke", !enabled)
                m.sheet = ""
            }
            SheetDivider()
        }
        if (lyrics.isEmpty()) {
            val busy = m.lyricsSearch.busy != null
            LibraryActionRow(if (busy) "Ищем текст…" else "Караоке · найти текст",
                "Автопоиск в LRCLIB, KuGou и NetEase. В приоритете русский и английский, затем оригинал.",
                Icons.Default.Search, compact = true) {
                if (!busy) m.lyricsSearch.request(m, song, manual = true)
            }
            SheetDivider()
        }
        LibraryActionRow(if (lyrics.isEmpty()) "Выбрать текст караоке" else "Заменить текст караоке",
            "Выбрать файл LRC с временными метками", Icons.Default.Add, compact = true) {
            lyricsTarget = song
            lyricsPicker.launch(arrayOf("*/*"))
        }
        if (remember(lyrics) { lyrics.script() == LyricScript.LATIN }) {
            SheetDivider()
            LibraryActionRow("Русский перевод", "Выбрать LRC с переводом над оригиналом",
                Icons.Default.Add, compact = true) {
                pickingTranslation = true
                lyricsTarget = song
                lyricsPicker.launch(arrayOf("*/*"))
            }
        }
        SheetDivider()
        LibraryActionRow("Выбрать свою обложку", "Установить фото из галереи", Icons.Default.Edit, compact = true) {
            openGalleryCover()
        }
        SheetDivider()
        LibraryActionRow("Найти обложку в интернете", "Посмотреть варианты из Deezer и iTunes", Icons.Default.Search, compact = true) {
            chooseCover(song)
        }
        if (currentArt != null) {
            SheetDivider()
            LibraryActionRow("Сбросить обложку", "Удалить сохранённую обложку трека", Icons.Default.Clear, compact = true) {
                m.job {
                    call(json("key" to song.id), m.host.covers::removeCover)
                    coverChanged(song)
                    m.refreshCoverCacheStats()
                    m.toast("Обложка сброшена")
                }
            }
        }
        SheetDivider()
        LibraryActionRow("Добавить в плейлист", "Выбрать плейлист в нижней панели", Icons.Default.Add, compact = true) {
            m.sheet = ""
            m.adding = true
        }
        SheetDivider()
        LibraryActionRow("Поделиться треком · ${m.speed}×", "Отправить копию с названием и обложкой на текущей скорости. Оригинал сохранится.", Icons.Default.Share, compact = true) {
            share(m)
        }
    }

    GnomDangerButton(
        text = if (confirm) "Подтвердить удаление из медиатеки" else "Удалить трек из медиатеки",
        onClick = {
            if (confirm) {
                m.remove(song)
                m.sheet = ""
            } else {
                confirm = true
            }
        },
        confirming = confirm,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun EqualizerSheet(m: PlayerModel) {
    val p = LocalPalette.current
    val presets = listOf(
        "Flat" to listOf(0, 0, 0, 0, 0, 0, 0),
        "Bass" to listOf(9, 9, 5, -1, -2, 2, 2),
        "Rock" to listOf(6, 6, 3, -3, 5, 7, 7),
        "Vocal" to listOf(-4, -4, 1, 7, 5, 1, 1),
    )
    val currentBands = m.bands.toList()
    var reverb by remember { mutableIntStateOf(m.prefs.getInt(RoomReverb.PREF, 0).coerceIn(0, 100)) }
    fun saveRoom() { m.prefs.edit().putInt(RoomReverb.PREF, reverb).apply() }
    DisposableEffect(m) { onDispose { saveRoom() } }

    // 4 preset chips row (exact v1.5 .eq-presets)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        presets.forEach { (label, values) ->
            val active = currentBands == values
            Box(
                Modifier
                    .weight(1f)
                    .height(34.dp)
                    .then(if (active) Modifier.gemSurface(p, CircleShape) else Modifier.glassLens(p, CircleShape))
                    .clickable { m.set("eqBands", JSONArray(values)) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    color = if (active) p.pillDark else p.textLight,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    val labels = listOf("30", "60", "230", "910", "3,6к", "14к", "18к")
    Text("Частота в Гц · усиление в дБ", color = p.textMuted, fontSize = 12.sp)
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        labels.forEachIndexed { idx, freq ->
            var gain by remember(currentBands[idx]) { mutableFloatStateOf(currentBands[idx].toFloat()) }
            val rounded = gain.roundToInt()
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (rounded > 0) "+$rounded" else "$rounded",
                    color = p.accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                VerticalEqSlider15(
                    value = gain,
                    onChange = { gain = it },
                    onFinished = {
                        val next = m.bands
                        next[idx] = gain.roundToInt().coerceIn(-12, 12)
                        m.set("eqBands", JSONArray(next.toList()))
                    },
                    modifier = Modifier.height(126.dp).fillMaxWidth(),
                )
                Text(freq, color = p.textMuted, fontSize = 11.sp, maxLines = 1)
            }
        }
    }

    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Реверберация", color = p.textLight, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(if (reverb == 0) "Выкл." else "$reverb%", color = p.accent, fontSize = 14.sp)
            Spacer(Modifier.width(10.dp))
            GnomSwitch(reverb > 0, { enabled ->
                reverb = if (enabled) m.prefs.getInt("last_room_level", 35).coerceIn(1, 100) else 0
                RoomReverb.level = reverb
                saveRoom()
            })
        }
        Slider(
            value = reverb.toFloat(), valueRange = 0f..100f,
            onValueChange = {
                reverb = it.roundToInt()
                RoomReverb.level = reverb
            },
            onValueChangeFinished = {
                if (reverb > 0) m.prefs.edit().putInt("last_room_level", reverb).apply()
                saveRoom()
            },
            modifier = Modifier.semantics { contentDescription = "Сила реверберации" },
        )
    }
}

@Composable
private fun VerticalEqSlider15(
    value: Float,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier,
) {
    val p = LocalPalette.current
    val latestChange by rememberUpdatedState(onChange)
    val latestFinish by rememberUpdatedState(onFinished)

    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                fun update(y: Float) {
                    val pad = 10.dp.toPx()
                    val span = (size.height - pad * 2).coerceAtLeast(1f)
                    val frac = (1f - (y - pad) / span).coerceIn(0f, 1f)
                    latestChange(-12f + frac * 24f)
                }
                update(down.position.y)
                drag(down.id) {
                    update(it.position.y)
                    it.consume()
                }
                latestFinish()
            }
        }
    ) {
        val cx = size.width / 2f
        val pad = 10.dp.toPx()
        val topY = pad
        val botY = size.height - pad
        val midY = (topY + botY) / 2f
        val frac = ((value + 12f) / 24f).coerceIn(0f, 1f)
        val thumbY = botY - (botY - topY) * frac

        // Track
        drawLine(Color.White.copy(alpha = 0.22f), Offset(cx, topY), Offset(cx, botY), 5.dp.toPx(), StrokeCap.Round)
        // Center 0 dB tick
        drawLine(Color.White.copy(alpha = 0.35f), Offset(cx - 7.dp.toPx(), midY), Offset(cx + 7.dp.toPx(), midY), 1.5.dp.toPx())
        // Active fill from center to thumb
        drawLine(p.accent, Offset(cx, midY), Offset(cx, thumbY), 5.dp.toPx(), StrokeCap.Round)
        // Thumb
        val r = 8.5.dp.toPx()
        if (p.glass) {
            drawCircle(
                Brush.radialGradient(listOf(Color.White, p.accent), Offset(cx - r * 0.25f, thumbY - r * 0.3f), r * 1.4f),
                r,
                Offset(cx, thumbY),
            )
            drawCircle(Color.White.copy(0.75f), r, Offset(cx, thumbY), style = Stroke(1.dp.toPx()))
        } else {
            drawCircle(p.accent, r, Offset(cx, thumbY))
        }
    }
}

@Composable
private fun HistoryChart(days: Map<LocalDate, Long>, start: LocalDate, today: LocalDate, hours: Boolean) {
    val p = LocalPalette.current
    var end by remember(today, start) { mutableStateOf(today) }
    val first = maxOf(start, end.minusDays(6))
    val dates = remember(first, end) { generateSequence(first) { it.plusDays(1) }.takeWhile { it <= end }.toList() }
    var selected by remember(end, first) { mutableStateOf(end) }
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM") }
    val peak = dates.maxOf { days[it] ?: 0L }.coerceAtLeast(60_000L)
    val seconds = (days[selected] ?: 0L) / 1000
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (hours) "Часы по дням" else "Минуты по дням", Modifier.weight(1f), color = p.textLight, fontWeight = FontWeight.Bold)
            for (back in listOf(true, false)) {
                val enabled = if (back) first > start else end < today
                IconButton(enabled = enabled, onClick = {
                    end = if (back) first.minusDays(1) else minOf(today, end.plusDays(7))
                }) {
                    Icon(if (back) Icons.Default.KeyboardArrowLeft else Icons.Default.KeyboardArrowRight,
                        if (back) "Раньше" else "Позже", tint = if (enabled) p.accent else p.textDim)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            for (date in dates) {
                val ms = days[date] ?: 0L
                val color = if (selected == date) p.accent else p.textMuted
                Column(Modifier.weight(1f).clickable { selected = date }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(chartTime(ms, hours), fontSize = if (hours) 10.sp else 11.sp, color = color, maxLines = 1)
                    Box(Modifier.height(84.dp).padding(vertical = 5.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.width(18.dp).fillMaxHeight().background(p.well, CircleShape))
                        Box(Modifier.width(18.dp).fillMaxHeight((ms.toFloat() / peak).coerceIn(0f, 1f))
                            .background(p.accent.copy(alpha = if (date == selected) 1f else 0.48f), CircleShape))
                    }
                    Text(date.format(fmt), fontSize = 10.sp, color = color, maxLines = 1)
                }
            }
        }
        Text("${selected.format(fmt)}  ·  ${listeningTime(seconds, hours)}",
            Modifier.padding(top = 10.dp), color = p.accent, fontSize = 13.sp)
    }
}

@Composable
private fun ListeningStatsSheet(m: PlayerModel) {
    val p = LocalPalette.current
    var period by remember { mutableStateOf(PeriodChoice.WEEK) }
    var hours by remember { mutableStateOf(m.prefs.getBoolean("statsHours", false)) }
    var today by remember { mutableStateOf(LocalDate.now()) }
    val start = period.start(today)
    val history by produceState<History?>(null, period, today, ListeningHistory.revision.intValue) {
        value = ListeningHistory.read(m.host, start, today)
    }
    val pending by produceState(emptyMap<LocalDate, Long>(), m.playing, ListeningHistory.revision.intValue) {
        m.host.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                today = LocalDate.now()
                value = splitDays(System.currentTimeMillis(), MediaPlaybackService.pendingListeningMillis(), ZoneId.systemDefault())
                delay(if (m.playing) 1000 else 60_000)
            }
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        for (choice in PeriodChoice.values()) {
            val active = choice == period
            Text(choice.label, Modifier.clip(CircleShape).background(if (active) p.accent else p.well)
                .clickable { period = choice }.padding(horizontal = 11.dp, vertical = 11.dp),
                color = if (active) p.pillDark else p.textLight, fontWeight = FontWeight.Medium, fontSize = 13.sp)
        }
    }
    val snapshot = history ?: return
    val counts = if (start == null) m.listens else snapshot.plays
    val total = remember(counts) { counts.values.sumOf { it.toLong() } }
    val top = remember(m.lib.songs, counts) {
        m.lib.songs.filter { it.id in counts }.sortedByDescending { counts[it.id] }.take(5)
    }
    val days = remember(snapshot.days, pending, start) {
        snapshot.days.toMutableMap().apply {
            for ((date, millis) in pending) if (start == null || date >= start) this[date] = (this[date] ?: 0L) + millis
        }
    }
    val seconds = (if (start == null) MediaPlaybackService.listeningMillis(m.host) else days.values.sum()) / 1000
    Column(
        Modifier.fillMaxWidth().sheetGroupSurface(p, 20.dp, highlighted = true).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        GnomSegmentedTabs("Минуты", "Часы", hours, onSelect = { selected ->
            hours = selected
            m.prefs.edit().putBoolean("statsHours", selected).apply()
        })
        Text("Время прослушивания", color = p.textLight, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Text(listeningTime(seconds, hours), color = p.accent, fontWeight = FontWeight.Bold,
            fontSize = if (hours) 24.sp else 30.sp, lineHeight = 32.sp)
        val fmt = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
        Text(when (start) {
            null -> "Все данные · график с версии 2.0.26"
            today -> today.format(fmt)
            else -> "${start.format(fmt)} — ${today.format(fmt)}"
        }, color = p.textMuted, fontSize = 12.sp)
    }
    HistoryChart(days, start ?: minOf(days.keys.minOrNull() ?: today, today), today, hours)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for ((label, number) in listOf("Разных треков" to counts.size, "Прослушиваний" to total)) {
            Column(Modifier.weight(1f).sheetGroupSurface(p, 16.dp).padding(14.dp)) {
                Text(number.toString(), color = p.textLight, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Text(label, color = p.textMuted, fontSize = 12.sp)
            }
        }
    }
    Text("Новые прослушивания засчитываются после 30 секунд. Прежние счётчики сохранены.",
        color = p.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
    SectionHeader("Любимый трек", first = true)
    if (top.isEmpty()) {
        Text("Здесь появится самая популярная песня из вашей медиатеки.", color = p.textMuted, fontSize = 14.sp)
    }
    top.forEachIndexed { index, song ->
        if (index == 1) SectionHeader("Следом в рейтинге", first = true)
        key(song.id) {
            TrackRow15(m, song, isCurrent = index == 0,
                onClick = { m.select(FREQUENT, song) }, listens = counts[song.id])
        }
    }
    GnomGhostButton("Часто слушаю", { m.mixId = FREQUENT; m.sheet = "mix" }, modifier = Modifier.fillMaxWidth())
}

private data class SheetPage(val page: String, val section: SettingsSection?) {
    val headerHeight = mutableIntStateOf(0)
    val depth get() = if (page == "folders") 2 else if (section != null) 1 else 0
}

@Composable
private fun SheetPages(
    page: String, section: SettingsSection?, settings: Boolean, back: () -> Unit, roll: SettingsRoll,
    content: @Composable ColumnScope.(SheetPage, ScrollState) -> Unit,
) {
    val current = remember(page, section) { SheetPage(page, section) }
    val panel = Modifier.fillMaxWidth().heightIn(max = 760.dp)
    if (!settings) {
        val scroll = key(page) { rememberScrollState() }
        Column(panel.modalSheetSurface(LocalPalette.current, 28.dp).clickable(enabled = false) {}) {
            content(current, scroll)
        }
        return
    }

    val enter = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(1f, tween(220)) }
    val onBack by rememberUpdatedState(back)
    // Keep an opaque backing outside the transition, including when both pages are fading.
    val background = LocalPalette.current.surface.copy(alpha = 1f)
    val shape = RoundedCornerShape(28.dp)
    Box(panel.graphicsLayer {
            scaleX = .96f + .04f * enter.value
            scaleY = scaleX
            translationY = 14.dp.toPx() * (1f - enter.value)
        }.then(roll.surface(background))
        .clip(shape).background(background)
        .border(1.dp, LocalPalette.current.borderSoft, shape)
        .clickable(enabled = false) {}) {
      AnimatedContent(
        targetState = current,
        transitionSpec = {
            val direction = if (targetState.depth > initialState.depth) 1 else -1
            val incoming = fadeIn(tween(190, 55)) + slideInHorizontally(tween(260)) { direction * it / 7 }
            val outgoing = fadeOut(tween(105)) + slideOutHorizontally(tween(180)) { -direction * it / 10 }
            (incoming togetherWith outgoing).using(SizeTransform { _, _ -> tween(250) })
        },
        label = "settingsNavigation",
    ) { visible ->
        // Keep the outgoing section's scroll position during its exit.
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxWidth().background(background).settingsSwipeUp(scroll, visible.headerHeight) {
            if (visible == current) onBack()
        }) { content(visible, scroll) }
      }
    }
}

// Scrolling to the last row cannot dismiss a page in the same gesture.
private fun Modifier.settingsSwipeUp(scroll: ScrollState, headerHeight: IntState, back: () -> Unit) =
    pointerInput(scroll) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val onHeader = down.position.y <= headerHeight.intValue + 36.dp.toPx()
            if (!onHeader && scroll.canScrollForward) return@awaitEachGesture
            val threshold = if (onHeader) 32.dp.toPx() else 64.dp.toPx()
            var vertical = false
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.singleOrNull { it.id == down.id } ?: break
                if (event.changes.size > 1) break
                val delta = change.position - down.position
                if (!vertical && delta.getDistance() > viewConfiguration.touchSlop) {
                    if (-delta.y <= kotlin.math.abs(delta.x)) break
                    vertical = true
                }
                if (vertical) change.consume()
                if (!change.pressed) {
                    if (vertical && -delta.y >= threshold && -delta.y > kotlin.math.abs(delta.x)) back()
                    break
                }
            }
        }
    }

private enum class SettingsSection(val title: String, val summary: String, val icon: ImageVector) {
    APPEARANCE("Плеер и оформление", "Интерфейс, цвета и фон", Icons.Default.Settings),
    PLAYBACK("Воспроизведение", "Скорость, автозапуск и кнопки", Icons.Default.PlayArrow),
    LIBRARY("Медиатека", "Папки для MP3, обложки и статистика", Icons.Default.Favorite),
    SYNC("Синхронизация", "Аккаунт по почте и Nextcloud", Icons.Default.Email),
    BACKUP("Обмен и копии", "Отправка и восстановление ZIP", Icons.Default.Share),
    ABOUT("О приложении", "Инструкция и обновления · ${BuildConfig.VERSION_NAME}", Icons.Default.Info),
}

@Composable
private fun SettingsSheet(m: PlayerModel, section: SettingsSection?, open: (SettingsSection) -> Unit) {
    val p = LocalPalette.current
    var exporting by remember { mutableStateOf(false) }
    when (section) {
        SettingsSection.APPEARANCE -> AppearanceSettings(m)
        SettingsSection.PLAYBACK -> PlaybackSettings(m)
        SettingsSection.LIBRARY -> LibrarySettings(m)
        SettingsSection.SYNC -> AccountSettings(m)
        SettingsSection.BACKUP -> BackupSettings(m, exporting) { exporting = it }
        SettingsSection.ABOUT -> AboutSettings(m)
        null -> for (item in SettingsSection.entries) {
            Row(
                Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp)
                    .clickable(role = Role.Button, onClickLabel = "Открыть") { open(item) }
                    .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val icon = Modifier.size(22.dp)
                Icon(item.icon, null, tint = p.accent,
                    modifier = if (item == SettingsSection.APPEARANCE) icon.turnGear() else icon)
                Column(Modifier.weight(1f)) {
                    Text(item.title, color = p.textLight, style = MaterialTheme.typography.titleSmall)
                    val busy = item == SettingsSection.BACKUP && exporting
                    Text(if (busy) "Подготовка архива…" else item.summary, color = p.textMuted,
                        fontSize = 12.sp, lineHeight = 16.sp)
                }
                Icon(Icons.Default.KeyboardArrowRight, null, tint = p.accent, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun AppearanceSettings(m: PlayerModel) {
    val p = LocalPalette.current
    val options = m.options
    if (BuildConfig.TAIGA) {
        LibraryActionRow("Кассетный плеер", if (m.options.optBoolean("taigaPanel", true))
            "Перейти к обычному плееру" else "Вернуться к Тайге", Icons.Default.Info) {
            m.set("taigaPanel", !m.options.optBoolean("taigaPanel", true))
            m.sheet = ""
        }
        LibraryActionRow("Добавить музыку", "Файлы, поиск и плейлисты", Icons.Default.Add) {
            m.sheet = "add"
        }
    }
    val classic = options.classicPlayer
    GnomSegmentedTabs(
        leftLabel = "Альтернативный",
        rightLabel = "Классический",
        selectedRight = classic,
        onSelect = { if (it != classic) m.set("playerLayout", if (it) "classic" else "studio") },
    )
    Text(if (classic) "Громкость и меню справа от обложки" else "Громкость и меню под кнопками воспроизведения",
        style = MaterialTheme.typography.bodySmall, color = p.textMuted)

    SectionHeader("Оформление")
    SettingRow15("Частые альбомы слева", m.autoAlbums, { m.set("albumsByPlays", it) },
        help = "Сортировать по прослушиваниям. Выключите для ручной перестановки альбомов.")
    GnomSegmentedTabs(
        leftLabel = "Жидкое стекло",
        rightLabel = "Обычный",
        selectedRight = !options.playerGlass,
        onSelect = { plain -> m.set(options.appearanceKey, if (plain) "plain" else "glass") },
    )
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        SettingRow15("Цвета обложки", options.followCover, { m.set("coverColors", it) },
            help = "Пластинки и кнопки меняют цвет вместе с обложкой. Если её нет, используется запасная палитра.")
    }
    if (options.followCover) {
        Text("Фон плеера и виджета", color = p.textMuted, style = MaterialTheme.typography.labelLarge)
        Row(Modifier.fillMaxWidth().selectableGroup().sheetGroupSurface(p, 16.dp).padding(4.dp)) {
            val current = options.coverBackground
            for (choice in CoverBackground.entries) {
                val selected = current == choice
                Box(
                    Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (selected) p.accent else Color.Transparent)
                        .selectable(selected, role = Role.RadioButton) { m.set("coverBackground", choice.key) }
                        .padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(choice.title, color = if (selected) p.pillDark else p.textSoft,
                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
                }
            }
        }
        Text("Запасная палитра", color = p.textMuted, style = MaterialTheme.typography.labelLarge)
    }
    val activeTheme = options.playerTheme
    val labels = if (classic) classicLabels else studioLabels
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        themeIds.forEachIndexed { index, id ->
            val label = labels[index]
            val sample = remember(classic, p.glass, id) { playerPalette(classic, id, p.glass) }
            val isActive = activeTheme == id
            Column(
                Modifier
                    .weight(1f)
                    .sheetGroupSurface(p, 16.dp, highlighted = isActive)
                    .clickable { m.set(options.playerThemeKey, id) }
                    .padding(vertical = 10.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    MiniVinylSwatch(sample.accent, sample.vinyl.labelFill, Modifier.size(38.dp))
                    if (isActive) {
                        Box(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .size(17.dp)
                                .clip(CircleShape)
                                .background(p.accent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Check, null, tint = p.pillDark, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                Text(
                    label,
                    color = if (isActive) p.accent else p.textLight,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PlaybackSettings(m: PlayerModel) {
    val p = LocalPalette.current
    val options = m.options
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Скорость · ${m.speed}×", color = p.textLight, modifier = Modifier.weight(1f))
            TextButton(onClick = { m.setLiveSpeed(1f, persist = true) }) { Text("Сбросить") }
        }
        Slider(value = m.speed, valueRange = 0.5f..1.5f, steps = 99,
            onValueChange = { m.setLiveSpeed(it) },
            onValueChangeFinished = { m.setLiveSpeed(m.speed, persist = true) },
            modifier = Modifier.semantics { contentDescription = "Скорость воспроизведения" })
        SheetDivider()
        SettingRow15("Автозапуск при прокрутке", options.optBoolean("autoPlayOnScroll", true), { m.set("autoPlayOnScroll", it) }, icon = Icons.Default.PlayArrow)
        SheetDivider()
        SettingRow15("Автопоиск текста караоке", options.optBoolean("onlineLyrics"), {
            m.set("onlineLyrics", it)
            if (it) m.set("karaoke", true)
        }, help = "Если нет местного LRC, плеер ищет текст в LRCLIB, затем при необходимости в KuGou и NetEase. Для поиска отправляются название и исполнитель, в KuGou также длительность.")
        SheetDivider()
        SettingRow15("Караоке вместо обложки", options.optBoolean("karaoke"), { m.set("karaoke", it) })
        SectionHeader("Подсветка караоке")
        Column(Modifier.fillMaxWidth().selectableGroup()) {
            for (mode in LyricHighlight.entries) {
                val chosen = mode == options.lyricHighlight()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .selectable(chosen, role = Role.RadioButton) { m.set("lyricHighlight", mode.name) },
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = chosen, onClick = null,
                        colors = RadioButtonDefaults.colors(selectedColor = p.accent, unselectedColor = p.textMuted))
                    Text(mode.label, color = if (chosen) p.accent else p.textLight, modifier = Modifier.padding(start = 12.dp))
                }
            }
        }
        SettingRow15("Синхронизация строк по вокалу", options.optBoolean("autoVocalStart", true),
            { m.set("autoVocalStart", it) },
            help = "Плеер проверяет начало каждой строки на устройстве. Когда голос звучит без пауз, остаются исходные метки. Ручной сдвиг имеет приоритет.")
        SheetDivider()
        SettingRow15("Смена трека кнопками громкости", options.optBoolean("volumeKeyControls", true), { m.set("volumeKeyControls", it) }, icon = Icons.Default.Menu)
    }
}

@Composable
private fun Mp3FolderSettings(m: PlayerModel) {
    val p = LocalPalette.current
    val scan = m.mp3
    val selection = scan.selection
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scan.addFolder(uri)
    }
    GnomSegmentedTabs(
        leftLabel = "Весь телефон",
        rightLabel = "Только папки",
        selectedRight = selection.foldersOnly,
        onSelect = { if (it != selection.foldersOnly) scan.foldersOnly(it) },
    )
    Text(if (selection.foldersOnly) "Поиск и автодобавление проверяют только выбранные папки и их подпапки."
        else "Поиск и автодобавление проверяют весь телефон. Добавьте папку, чтобы ограничить поиск.",
        color = p.textMuted, fontSize = 14.sp, lineHeight = 19.sp)
    GnomGhostButton("Добавить папку", { picker.launch(null) }, Modifier.fillMaxWidth(), minHeight = 48.dp)
    if (selection.trees.isNotEmpty()) {
        if (!selection.foldersOnly) Text("Сохранённые папки · фильтр выключен", color = p.textMuted, fontSize = 13.sp)
        Column(Modifier.fillMaxWidth().sheetGroupSurface(p).padding(horizontal = 12.dp)) {
            for ((i, tree) in selection.trees.withIndex()) {
                if (i > 0) SheetDivider()
                val label = remember(tree) { folderLabel(tree) }
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(label, color = p.textLight, fontSize = 14.sp, lineHeight = 19.sp)
                        if (tree in scan.failures) {
                            Text("Нет доступа. Выберите папку заново.", color = p.accent, fontSize = 13.sp)
                        }
                    }
                    IconButton(onClick = { scan.removeFolder(tree) }) {
                        Icon(Icons.Default.Clear, "Убрать папку из поиска · $label", tint = p.textMuted)
                    }
                }
            }
        }
        Text("Если убрать папку, уже добавленные треки останутся в медиатеке.",
            color = p.textMuted, fontSize = 12.sp, lineHeight = 17.sp)
    } else if (selection.foldersOnly) {
        Text("Пока не выбрана папка, поиск приостановлен.", color = p.textMuted, fontSize = 13.sp)
    }
    if (scan.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent)
    GnomPrimaryButton(if (scan.busy) "Ищем MP3…" else "Найти MP3", { scan.scan() },
        Modifier.fillMaxWidth(), enabled = !scan.busy && (!selection.foldersOnly || selection.trees.isNotEmpty()),
        minHeight = 48.dp)
    if (scan.result.isNotBlank()) Text(scan.result, color = p.textLight, fontSize = 14.sp)
}

@Composable
private fun LibrarySettings(m: PlayerModel) {
    val p = LocalPalette.current
    val options = m.options
    GnomGhostButton("Статистика прослушивания", { m.sheet = "stats" }, modifier = Modifier.fillMaxWidth())
    val auto = options.optBoolean("autoImportMp3")
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        LibraryActionRow("Папки для MP3", "Выбрать папки для поиска и автодобавления", Icons.Default.Search) {
            m.mp3.open()
        }
        Text(m.mp3.scopeLabel(), color = p.textMuted, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp))
        SheetDivider()
        SettingRow15("Автодобавление MP3", auto, { m.set("autoImportMp3", it) },
            help = "Искать новые MP3 в выбранных папках или на всём телефоне при запуске и изменениях в медиатеке Android.",
            icon = Icons.Default.Add)
        if (auto) {
            SheetDivider()
            SettingRow15("Добавлять в загрузки", options.optBoolean("autoMp3ToDownloads", true),
                { m.set("autoMp3ToDownloads", it) },
                help = "Новые MP3 из автопоиска появятся в плейлисте downloads. Если выключить, они попадут только в медиатеку. Уже добавленные треки останутся на месте.",
                icon = Icons.Default.Add)
        }
        SheetDivider()
        Row(
            Modifier.fillMaxWidth().padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "${if (auto) "Активно" else "Выключено"} · треков ${m.lib.songs.size}",
                color = p.textMuted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            GnomGhostButton(if (m.mp3.busy) "Поиск…" else "Найти MP3", {
                if (m.mp3.selection.foldersOnly && m.mp3.selection.trees.isEmpty()) m.mp3.open() else m.mp3.scan()
            }, enabled = !m.mp3.busy, minHeight = 44.dp)
        }
    }
    GnomGhostButton("Показать все треки", { m.showAllTracks() }, modifier = Modifier.fillMaxWidth())
    SectionHeader("Обложки")
    CoverSettings(m)
}

@Composable
private fun CoverSettings(m: PlayerModel) {
    val p = LocalPalette.current
    val options = m.options
    val bakeCovers = options.optBoolean("bakeCovers", true)
    val noCovers = options.optBoolean("noCovers")
    LaunchedEffect(Unit) { m.refreshCoverCacheStats() }
    Column(Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(horizontal = 13.dp)) {
        SettingRow15(
            "Автопоиск обложек",
            options.optBoolean("onlineCovers"),
            { m.set("onlineCovers", it) },
            help = "Искать недостающие обложки в Deezer и iTunes по исполнителю и названию трека.",
            icon = Icons.Default.Search,
        )
        SheetDivider()
        SettingRow15(
            "Запекание обложек",
            bakeCovers,
            { m.set("bakeCovers", it) },
            help = "Сохранять найденные обложки на телефоне для быстрого открытия без интернета.",
            icon = Icons.Default.Check,
        )
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val cacheStatus = when {
                m.bakeRunning -> (if (m.bakeDone == m.bakeTotal) "Повторная попытка" else "Проверено ${m.bakeDone} из ${m.bakeTotal}") +
                    "\nС обложкой: ${m.bakeTotal - m.bakeMissing}"
                m.bakeTotal > 0 && bakeCovers && !noCovers -> "С обложкой: ${m.bakeTotal - m.bakeMissing} · Без: ${m.bakeMissing}\nКэш: ${formatCoverBytes(m.bakeCachedBytes)}"
                m.bakeCachedCount > 0 -> "В кэше: ${m.bakeCachedCount} · ${formatCoverBytes(m.bakeCachedBytes)}"
                else -> "Кэш обложек пуст"
            }
            Text(
                cacheStatus,
                color = p.textMuted,
                fontSize = 11.5.sp,
                modifier = Modifier.weight(1f),
            )
            if (bakeCovers && !noCovers && !m.bakeRunning && m.lib.songs.isNotEmpty()) {
                GnomGhostButton(
                    "Загрузить",
                    { m.startBackgroundCoverBaking(forceRetryMissing = true) },
                    minHeight = 32.dp,
                )
            }
            if (m.bakeCachedCount > 0 || m.bakeCachedBytes > 0L) {
                GnomGhostButton(
                    "Очистить",
                    { m.clearBakedCoversCache() },
                    minHeight = 32.dp,
                )
            }
        }
        SheetDivider()
        SettingRow15("Винил вместо обложек", noCovers, { m.set("noCovers", it) },
            help = "Пока включён винил, автопоиск и запекание приостановлены.", icon = Icons.Default.Star)
    }
}

@Composable
private fun AccountSettings(m: PlayerModel) {
    val p = LocalPalette.current
    val cloud = m.cloud
    SectionHeader("Аккаунт по почте", first = true)
    val sb = m.supabase
    var byPassword by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            Icon(Icons.Default.Email, null, tint = p.accent, modifier = Modifier.size(20.dp))
            Text("Синхронизация плейлистов", color = p.textLight, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        }

        if (!sb.isSignedIn && sb.awaitingOtp) {
            Text(
                "Введите код подтверждения из письма, отправленного на ${sb.emailInput.trim()}:",
                color = p.textMuted,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            GnomTextInput(
                value = sb.otpInput,
                onValueChange = { sb.otpInput = it.filter { ch -> ch.isDigit() }.take(8) },
                placeholder = "Код из письма",
                keyboardType = KeyboardType.Number,
                imeAction = ImeAction.Done,
                onImeAction = { sb.verifyOtp() },
            )
            GnomPrimaryButton(
                text = "Подтвердить код",
                onClick = { sb.verifyOtp() },
                enabled = !sb.busy && EmailCode.valid(sb.otpInput),
                modifier = Modifier.fillMaxWidth(),
            )
            val wait by produceState(0, sb.nextCodeAt) {
                do {
                    val left = (sb.nextCodeAt - System.currentTimeMillis()).coerceIn(0L, 60000L)
                    value = ((left + 999L) / 1000L).toInt()
                    if (value > 0) kotlinx.coroutines.delay(1000)
                } while (value > 0)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GnomGhostButton(if (wait > 0) "Ещё раз · $wait с" else "Ещё раз", { sb.requestCode() }, enabled = !sb.busy && wait == 0, modifier = Modifier.weight(1f))
                GnomGhostButton("Назад", { sb.cancelOtp() }, enabled = !sb.busy, modifier = Modifier.weight(1f))
            }
        } else if (!sb.isSignedIn) {
            Text(
                "Сохраняет плейлисты, лайки, переименования треков и настройки (без MP3-файлов). После переустановки войдите по почте и нажмите «Восстановить».",
                color = p.textMuted,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            GnomTextInput(
                value = sb.emailInput,
                onValueChange = { sb.emailInput = it },
                placeholder = "Почта (email@example.com)",
                keyboardType = KeyboardType.Email,
                imeAction = if (byPassword) ImeAction.Next else ImeAction.Done,
                onImeAction = { if (!byPassword) sb.requestCode() },
            )
            if (byPassword) GnomTextInput(
                value = sb.passwordInput,
                onValueChange = { sb.passwordInput = it },
                placeholder = "Пароль (от 6 символов)",
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                onImeAction = { sb.signIn() },
                trailing = {
                    Text(
                        if (showPassword) "Скрыть" else "Показать",
                        color = p.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable { showPassword = !showPassword },
                    )
                },
            )
            if (!byPassword) Text("Для нового адреса мы создадим аккаунт после подтверждения почты.",
                color = p.textMuted, fontSize = 12.sp)
            GnomPrimaryButton(
                if (byPassword) "Войти" else "Получить код",
                { if (byPassword) sb.signIn() else sb.requestCode() },
                enabled = !sb.busy && sb.emailInput.isNotBlank(), modifier = Modifier.fillMaxWidth(),
            )
            GnomGhostButton(if (byPassword) "Войти по коду" else "Уже есть пароль? Войти", {
                byPassword = !byPassword
                sb.passwordInput = ""
                sb.status = ""
            }, enabled = !sb.busy, modifier = Modifier.fillMaxWidth())
        } else {
            Text(sb.signedInEmail, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            if (sb.remoteSummary.isNotBlank()) {
                Text(sb.remoteSummary, color = p.accent, fontSize = 12.sp)
            }
            SheetDivider()
            SettingRow15(
                title = "Автосохранение",
                help = "Автоматически обновлять плейлисты, лайки и настройки в облаке",
                checked = sb.autoSync,
                onCheckedChange = { sb.setAutoSyncEnabled(it) },
            )
            SheetDivider()
            if (sb.confirmRestore) {
                Text(
                    "Восстановить плейлисты, лайки и настройки из облака? Текущие списки будут заменены.",
                    color = p.textSoft,
                    fontSize = 12.5.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GnomGhostButton("Отмена", { sb.confirmRestore = false }, modifier = Modifier.weight(1f))
                    GnomPrimaryButton("Восстановить", { sb.restoreNow() }, enabled = !sb.busy, modifier = Modifier.weight(1f))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GnomPrimaryButton("Сохранить", { sb.pushNow() }, enabled = !sb.busy, modifier = Modifier.weight(1f))
                    GnomGhostButton("Восстановить", { sb.confirmRestore = true }, enabled = !sb.busy, modifier = Modifier.weight(1f))
                }
                Text(
                    "Выйти из аккаунта",
                    color = p.textSoft,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable(enabled = !sb.busy) { sb.signOut() }.padding(top = 6.dp),
                )
            }
        }
        if (sb.status.isNotBlank()) {
            Text(sb.status, color = p.accent, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }

    SectionHeader("Личное облако")
    Column(
        Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            IconNextcloud15(p.accent)
            Text("Nextcloud", color = p.textLight, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
        }

        if (cloud.busy) {
            GnomGhostButton("Остановить", { cloud.run("cancel") }, modifier = Modifier.fillMaxWidth())
        } else if (cloud.user.isBlank()) {
            Text(
                "Создайте аккаунт по почте у провайдера Nextcloud. Введите адрес сервера из письма и подтвердите вход в браузере.",
                color = p.textMuted,
                fontSize = 12.5.sp,
                lineHeight = 18.sp,
            )
            GnomTextInput(cloud.server, { cloud.server = it }, "https://cloud.example.com")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GnomGhostButton("Регистрация", { cloud.run("signup") }, modifier = Modifier.weight(1f))
                GnomPrimaryButton("Войти", { cloud.run("connect") }, modifier = Modifier.weight(1f))
            }
        } else {
            Text(cloud.user, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            SheetDivider()
            SettingRow15(
                "Автосохранение",
                cloud.enabled,
                { cloud.run("auto") },
                help = "Новые треки через Wi-Fi или мобильную сеть. При первой загрузке сохраняется вся медиатека.",
            )
            SheetDivider()
            if (cloud.status.isNotBlank()) {
                Text(cloud.status, color = p.accent, fontSize = 12.sp)
            }
            if (cloud.confirm.isNotBlank()) {
                Text(
                    if (cloud.confirm == "backup") "Заменить копию в облаке?" else "Заменить медиатеку на телефоне?",
                    color = p.textSoft,
                    fontSize = 13.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GnomGhostButton("Отмена", { cloud.confirm = "" }, modifier = Modifier.weight(1f))
                    GnomPrimaryButton("Продолжить", { cloud.run("yes") }, modifier = Modifier.weight(1f))
                }
            } else {
                Text("«Сохранить» обновит всю копию, включая плейлисты и настройки.", color = p.textMuted, fontSize = 12.5.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GnomPrimaryButton("Сохранить", { cloud.run("backup") }, modifier = Modifier.weight(1f))
                    GnomGhostButton("Восстановить", { cloud.run("restore") }, modifier = Modifier.weight(1f))
                }
                Text(
                    "Выйти из аккаунта",
                    color = p.textSoft,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { cloud.run("logout") }.padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun AboutSettings(m: PlayerModel) {
    val p = LocalPalette.current
    LibraryActionRow("Инструкция", "Показать подсказки на экране плеера", Icons.Default.Info) {
        m.adding = false
        m.sheet = ""
        m.guide.start(m.feed.isNotEmpty())
    }
    Row(
        Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("GnomMusic " + BuildConfig.VERSION_NAME, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(m.updateText.ifBlank { "Проверка обновлений GitHub Releases" }, color = p.textMuted, fontSize = 12.sp)
        }
        val hasUpdate = m.update.text("version").isNotEmpty()
        GnomPrimaryButton(
            text = when {
                m.updateBusy -> "Отмена"
                m.update.optBoolean("ready") -> "Установить"
                hasUpdate -> "Скачать"
                else -> "Проверить"
            },
            onClick = { if (hasUpdate) m.install() else m.checkUpdate(true) },
            minHeight = 38.dp,
        )
    }

    GnomGhostButton("Что нового", {
        m.sheet = ""
        m.newsVisible = true
    }, modifier = Modifier.fillMaxWidth())

    GnomGhostButton("Пользовательское соглашение", { m.sheet = "terms" }, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun BackupSettings(m: PlayerModel, exporting: Boolean, setExporting: (Boolean) -> Unit) {
    val p = LocalPalette.current
    fun exportAudio(target: String, tracksOnly: Boolean) {
        if (tracksOnly && m.lib.songs.isEmpty()) {
            m.toast("Нет треков для отправки")
            return
        }
        setExporting(true)
        val snapshot = m.lib.copy(options = m.options.toString())
        m.job {
            try {
                val raw = withContext(Dispatchers.IO) {
                    if (tracksOnly) json("tracks" to JSONArray(snapshot.songs.map { it.encode() })).toString()
                    else snapshot.export()
                }
                call(json("json" to raw, "target" to target, "tracksOnly" to tracksOnly), m.host.files::exportBackup)
            } finally {
                setExporting(false)
                m.progress = ""
            }
        }
    }

    fun importAudio(restoreLibrary: Boolean) {
        m.job {
            try {
                val result = call(action = m.host.files::importBackupFile)
                if (result.optBoolean("cancelled")) return@job
                val raw = result.getString("json")
                val source = withContext(Dispatchers.IO) { org.json.JSONObject(raw) }
                if (restoreLibrary && !source.optBoolean("tracksOnly")) {
                    m.restore(raw)
                } else if (result.optBoolean("isBundle")) {
                    val audio = withContext(Dispatchers.Default) { sharedAudioRows(source) }
                    if (m.importTracks(audio).isEmpty()) m.toast("Новых треков нет")
                } else {
                    m.toast("Выберите ZIP с аудиофайлами")
                }
            } finally {
                m.progress = ""
            }
        }
    }

    Column(
        Modifier.fillMaxWidth().sheetGroupSurface(p, 18.dp).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (exporting) {
            GnomGhostButton("Отменить сборку", { m.job { call(action = m.host.files::cancelExport) } }, modifier = Modifier.fillMaxWidth())
        } else {
            Text("Только музыка, без плейлистов и настроек", color = p.textMuted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GnomGhostButton("В Telegram", { exportAudio("telegram", true) }, modifier = Modifier.weight(1f))
                GnomGhostButton("Поделиться", { exportAudio("share", true) }, modifier = Modifier.weight(1f))
            }
            GnomGhostButton("Добавить треки из ZIP", { importAudio(false) }, modifier = Modifier.fillMaxWidth())
            SheetDivider()
            Text("Полная копия с плейлистами и настройками", color = p.textMuted, fontSize = 12.sp)
            GnomGhostButton("Создать полную копию", { exportAudio("share", false) }, modifier = Modifier.fillMaxWidth())
            GnomGhostButton("Восстановить полную копию", { importAudio(true) }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun ColumnScope.InternetSheet(m: PlayerModel) {
    val p = LocalPalette.current
    val c = m.catalog

    DisposableEffect(Unit) {
        onDispose { c.stopPreview() }
    }

    val visibleSongs = c.filteredSongs()

    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Search bar with clear button + keyboard Search action
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            GnomTextInput(
                value = c.query,
                onValueChange = { c.query = it.take(180) },
                placeholder = "Исполнитель, трек или ремикс…",
                imeAction = ImeAction.Search,
                onImeAction = { if (c.query.isNotBlank()) c.search() },
                leading = { IconSearch15(p.textDim, Modifier.size(18.dp)) },
                trailing = if (c.query.isNotEmpty()) {
                    {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable {
                                    c.query = ""
                                    c.stopPreview()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("✕", color = p.textLight, fontSize = 11.sp)
                        }
                    }
                } else null,
                modifier = Modifier.weight(1f),
            )
            GnomPrimaryButton(
                text = if (c.busy) "Стоп" else "Найти",
                onClick = { if (c.busy) c.cancel() else c.search() },
                enabled = c.busy || c.query.isNotBlank(),
            )
        }

        // Filter chips: Все | Скачать | Ремиксы | Превью
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SearchFilter.entries.forEach { tab ->
                val active = c.filter == tab
                Box(
                    Modifier
                        .weight(1f)
                        .height(32.dp)
                        .then(if (active) Modifier.gemSurface(p, CircleShape) else Modifier.glassLens(p, CircleShape))
                        .clickable {
                            c.filter = tab
                            if (tab == SearchFilter.REMIX && c.query.isNotBlank() && !c.busy) {
                                c.search(remixBoost = true)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        tab.label,
                        color = if (active) p.pillDark else p.textSoft,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }

        // Recent search history + quick genre chips when no results yet
        if (c.songs.isEmpty() && !c.busy) {
            if (c.history.isNotEmpty()) {
                Text("Недавние запросы", color = p.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(c.history) { term ->
                        Row(
                            Modifier
                                .glassLens(p, CircleShape)
                                .clickable { c.search(term) }
                                .padding(start = 11.dp, end = 7.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(term, color = p.textSoft, fontSize = 12.sp, maxLines = 1)
                            Text(
                                "×",
                                color = p.textDim,
                                fontSize = 14.sp,
                                modifier = Modifier.clickable { c.removeHistory(term) },
                            )
                        }
                    }
                }
            }
            Text("Популярные теги", color = p.textMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("phonk", "remix", "slowed", "lo-fi", "rock", "electronic")) { tag ->
                    Box(
                        Modifier
                            .glassLens(p, CircleShape)
                            .clickable { c.search(tag) }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(tag, color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        if (c.busy) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(Modifier.size(18.dp), color = p.accent, strokeWidth = 2.dp)
                Text(c.info.ifBlank { "Ищу по каталогам…" }, color = p.accent, fontSize = 12.5.sp)
            }
        } else if (c.info.isNotBlank()) {
            Text(c.info, color = p.accent, fontSize = 12.sp)
        }

        LazyColumn(
            Modifier.weight(1f, fill = false).heightIn(max = 420.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(visibleSongs, key = { it.id }) { track ->
                val isPreview = c.previewId == track.id
                val isDownloading = c.downloadingId == track.id
                val inLibrary = remember(m.lib.songs, track.id) { c.isAlreadyInLibrary(track) }
                val thumb by produceState<ImageBitmap?>(null, track.coverUrl) {
                    value = c.loadThumb(track.coverUrl)
                }

                Row(
                    Modifier
                        .fillMaxWidth()
                        .sheetGroupSurface(p, 14.dp, highlighted = isPreview)
                        .clickable { c.togglePreview(track) }
                        .padding(horizontal = 9.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Cover art with ▶ / ■ preview overlay
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(p.well),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (thumb != null) {
                            Image(thumb!!, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        } else {
                            VinylDiscBadge(Modifier.size(34.dp))
                        }
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (isPreview) 0.56f else 0.36f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isPreview && c.previewLoading) {
                                CircularProgressIndicator(Modifier.size(18.dp), color = p.accent, strokeWidth = 2.dp)
                            } else {
                                Text(
                                    text = if (isPreview) "■" else "▶",
                                    color = if (isPreview) p.accent else Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // Title + metadata line
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            track.title,
                            color = if (isPreview) p.accent else p.textLight,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (track.durationSec > 0) {
                                Text(formatDuration(track.durationSec.toDouble()), color = p.textDim, fontSize = 11.sp)
                            }
                            val badge = when (track.source) {
                                "jamendo" -> "JAMENDO · MP3"
                                "audius" -> "AUDIUS · ${track.format.uppercase()}"
                                "archive" -> "ARCHIVE · MP3"
                                "ccmixter" -> "CCMIXTER · ${track.format.uppercase()}"
                                "deezer" -> "Deezer · только превью"
                                "itunes" -> "iTunes · только превью"
                                else -> track.source.uppercase()
                            }
                            Text(
                                badge,
                                color = if (track.downloadable) p.accent else p.textMuted,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Download button / Already downloaded / Preview badge
                    if (track.downloadable) {
                        Box(
                            Modifier
                                .size(38.dp)
                                .then(
                                    when {
                                        inLibrary -> Modifier.clip(CircleShape).background(p.accent.copy(alpha = 0.22f))
                                        isDownloading -> Modifier.glassLens(p, CircleShape)
                                        else -> Modifier.gemSurface(p, CircleShape)
                                    }
                                )
                                .clickable(enabled = !isDownloading && !inLibrary) { c.save(track) },
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                isDownloading -> CircularProgressIndicator(Modifier.size(18.dp), color = p.accent, strokeWidth = 2.dp)
                                inLibrary -> Icon(Icons.Default.Check, "В медиатеке", tint = p.accent, modifier = Modifier.size(18.dp))
                                else -> Text("↓", color = p.pillDark, fontSize = 17.sp, fontWeight = FontWeight.Black)
                            }
                        }
                    }
                }
            }
        }
    }
}
