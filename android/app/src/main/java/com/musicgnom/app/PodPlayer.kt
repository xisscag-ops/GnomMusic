package com.musicgnom.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlin.math.*

private val ink = Color(0xff172335)
private val blue = Color(0xff167ee8)
private val silver = Brush.horizontalGradient(listOf(Color(0xffadb2b8), Color(0xffe6e9ec),
    Color(0xfffafafa), Color(0xffd5d9de), Color(0xffaeb3ba)))

@Composable
internal fun PodPlayer(m: PlayerModel) {
    var menu by remember { mutableStateOf(false) }
    var drawer by remember { mutableStateOf(false) }
    var cursor by remember { mutableIntStateOf(0) }
    var seek by remember(m.song?.id) { mutableStateOf(false) }
    var pulse by remember { mutableIntStateOf(0) }
    var volume by remember { mutableStateOf(false) }
    LaunchedEffect(pulse) {
        if (pulse > 0) { volume = true; delay(1400); volume = false }
    }
    val entries = listOf("Сейчас играет", "Плейлисты и треки", "Поиск", "Добавить музыку",
        "Эквалайзер", "Перемешать", "Повтор", "Настройки")
    fun choose(i: Int) {
        when (i) {
            1 -> drawer = true
            2 -> m.sheet = "search"
            3 -> m.sheet = "add"
            4 -> m.sheet = "eq"
            5 -> m.toggleShuffle()
            6 -> m.set("repeat", !m.options.optBoolean("repeat"))
            7 -> m.sheet = "settings"
        }
        menu = i == 5 || i == 6
        cursor = i
    }
    fun back() {
        menu = !menu
        seek = false
        volume = false
    }
    BackHandler((menu || seek) && !drawer && m.sheet.isEmpty()) {
        if (seek) seek = false else back()
    }
    fun skip(step: Int) {
        if (m.song == null) m.sheet = "add" else m.play(m.index + step)
    }
    val turn = rememberUpdatedState<(Float) -> Unit> { delta ->
        when {
            menu -> cursor = (cursor + delta.toInt()).coerceIn(entries.indices)
            seek -> if (m.duration > 0) {
                m.position = (m.position + delta.toLong() * 3000L).coerceIn(0L, m.duration)
                m.command(MediaPlaybackService.ACTION_SEEK_NATIVE, m.position)
            }
            else -> {
                m.musicVolume.state.adjust((m.musicVolume.state.fraction + delta / 15f).coerceIn(0f, 1f))
                pulse++
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(silver).safeDrawingPadding().padding(16.dp)) {
        val wide = maxWidth > maxHeight
        val diameter = if (wide) minOf(maxWidth * .42f, maxHeight * .95f)
            else minOf(maxWidth * .88f, maxHeight * .48f)
        val height = if (wide) maxHeight else minOf(maxHeight - diameter - 16.dp, maxWidth * .86f)
        val width = if (wide) maxWidth - diameter - 20.dp else maxWidth
        Column(Modifier.align(if (wide) Alignment.CenterStart else Alignment.TopCenter)
            .size(width, height).shadow(3.dp, RoundedCornerShape(19.dp))
            .background(Color(0xff16181b)).padding(11.dp).clip(RoundedCornerShape(7.dp))
            .background(Color.White)) {
            Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.White, Color(0xffbdc7d1))))
                .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (menu) "GnomMusic" else "Сейчас играет", Modifier.weight(1f), color = ink,
                    fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Text(if (m.playing) "▶" else "Ⅱ", color = blue, fontWeight = FontWeight.Bold)
            }
            if (menu) {
                val list = rememberLazyListState()
                LaunchedEffect(cursor) {
                    if (list.layoutInfo.visibleItemsInfo.none { it.index == cursor && it.offset >= 0 &&
                            it.offset + it.size <= list.layoutInfo.viewportEndOffset }) list.scrollToItem(cursor)
                }
                LazyColumn(state = list) {
                    items(entries.size) { i ->
                        val color = if (cursor == i) Color.White else ink
                        Row(Modifier.fillMaxWidth().background(if (cursor == i) blue else Color.White)
                            .clickable { choose(i) }.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text(entries[i], Modifier.weight(1f), color = color, fontWeight = FontWeight.SemiBold)
                            val flag = when (i) { 5 -> "shuffle"; 6 -> "repeat"; else -> null }
                            Text(if (flag == null) "›" else if (m.options.optBoolean(flag)) "Вкл" else "Выкл", color = color)
                        }
                    }
                }
            } else PodDisplay(m, volume, seek)
        }
        Box(Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter)
            .size(diameter).shadow(3.dp, CircleShape).background(Color(0xfffcfcfd))
            .pointerInput(Unit) {
                var angle = 0f
                fun phase(p: Offset) = atan2(p.y - size.height / 2f, p.x - size.width / 2f)
                detectDragGestures(onDragStart = { angle = 0f }) { change, _ ->
                    if ((change.position - Offset(size.width / 2f, size.height / 2f)).getDistance() > size.width * .19f) {
                        val d = phase(change.position) - phase(change.previousPosition)
                        angle += atan2(sin(d), cos(d))
                        val steps = (angle / .24f).toInt()
                        if (steps != 0) {
                            turn.value(steps.toFloat())
                            angle -= steps * .24f
                        }
                    }
                }
            }) {
            val inset = diameter * .15f - 24.dp
            val key = Modifier.size(48.dp).clip(CircleShape)
            Box(Modifier.align(Alignment.TopCenter).offset(y = inset).size(84.dp, 48.dp)
                .clickable { back() }, contentAlignment = Alignment.Center) {
                Text("MENU", color = ink, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            }
            for (step in listOf(-1, 1)) {
                Row(Modifier.align(if (step < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .offset(x = inset * -step.toFloat()).then(key)
                    .semantics { contentDescription = if (step < 0) "Предыдущий трек" else "Следующий трек" }
                    .clickable { skip(step) }.rotate(if (step < 0) 180f else 0f),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    repeat(2) { Icon(Icons.Default.PlayArrow, null, Modifier.size(15.dp).scale(1.6f), tint = ink) }
                    Box(Modifier.size(3.dp, 16.dp).background(ink))
                }
            }
            Row(Modifier.align(Alignment.BottomCenter).offset(y = -inset).then(key)
                .semantics { contentDescription = "Воспроизведение или пауза" }
                .clickable { if (m.song == null) m.sheet = "add" else m.toggle() },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.PlayArrow, null, tint = ink)
                repeat(2) { Box(Modifier.padding(end = 3.dp).size(4.dp, 15.dp).background(ink)) }
            }
            Box(Modifier.align(Alignment.Center).size(diameter * .39f).shadow(2.dp, CircleShape)
                .background(silver).clickable(onClickLabel = if (menu) "Выбрать" else "Переключить перемотку") {
                    if (menu) choose(cursor) else if (m.song == null) m.sheet = "add"
                    else { volume = false; seek = !seek }
                })
        }
    }
    if (drawer) TaigaDrawer(m) { drawer = false }
}

@Composable
private fun ColumnScope.PodDisplay(m: PlayerModel, volume: Boolean, seek: Boolean) {
    val song = m.song
    Row(Modifier.weight(1f).fillMaxWidth().clickable { m.sheet = if (song == null) "add" else "track" }
        .padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val image = song?.let { cover(m, it).value }
        Box(Modifier.fillMaxWidth(.42f).aspectRatio(1f).shadow(4.dp, RoundedCornerShape(4.dp))
            .background(Brush.linearGradient(listOf(blue, ink))), contentAlignment = Alignment.Center) {
            if (image != null) Image(image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text("♫", color = Color.White, fontSize = 36.sp)
        }
        Column(Modifier.padding(start = 14.dp)) {
            val parts = song?.title?.split(" — ", " – ", " - ", limit = 2)
            Text(parts?.last() ?: "Добавить музыку", color = ink, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
            if (parts?.size == 2) Text(parts.first(), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (song != null) Text("${m.index + 1} из ${m.feed.size}", color = Color.DarkGray, fontSize = 13.sp)
        }
    }
    fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)
    val ratio = if (volume) m.musicVolume.state.fraction else m.position.toFloat() / m.duration.coerceAtLeast(1L)
    Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
        Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Color(0xffdae0e6))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(ratio.coerceIn(0f, 1f)).background(blue))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (volume) "Громкость" else time(m.position), color = ink, fontSize = 13.sp)
            if (seek) Text("Перемотка", color = blue, fontSize = 13.sp)
            Text(if (volume) "${(ratio * 100).roundToInt()}%" else time(m.duration.coerceAtLeast(0L)), color = ink, fontSize = 13.sp)
        }
    }
}
