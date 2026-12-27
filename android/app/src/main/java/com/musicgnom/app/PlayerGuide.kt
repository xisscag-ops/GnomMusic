package com.musicgnom.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Hint(val title: String, val body: String) {
    FEED("Лента треков", "Сведите пальцы один раз для двух столбцов и ещё раз для четырёх. Нажмите на обложку в любой сетке, чтобы включить трек. Разведите пальцы в сетке из четырёх столбцов, чтобы увеличить обложки без смены песни."),
    RECORD("Пластинка", "Одно нажатие ставит музыку на паузу или продолжает её. Два нажатия добавляют трек в любимые. Удерживайте пластинку, чтобы открыть меню."),
    EXPAND("На весь экран", "Нажмите на стрелки, чтобы развернуть плеер. Повторное нажатие вернёт плейлисты."),
    CONTROLS("Воспроизведение", "Перетащите ползунок для перемотки. Кнопки по краям включают повтор и случайный порядок."),
    SHELF("Плейлисты", "Потяните белую полоску вверх для двух рядов или вниз для одного. Когда останется один ряд, потяните полоску вниз, чтобы развернуть плеер на весь экран. Чтобы вернуть плейлисты, проведите вверх по верхней полоске. Нажмите на альбом для выбора песни, потяните его вниз для настроек или удерживайте для перестановки."),
    ADD("Добавить песню", "Нажмите плюс и выберите плейлист. Чтобы выйти из режима добавления, нажмите крестик."),
    SEARCH("Поиск", "Введите название песни или имя исполнителя. В результатах с пометкой «Только превью» доступен фрагмент."),
    EQ("Эквалайзер", "Настройте частоты и добавьте реверберацию прямо во время воспроизведения."),
    VOLUME("Громкость", "Проведите по шкале под кнопкой паузы вправо, чтобы увеличить громкость, или влево, чтобы уменьшить."),
    SETTINGS("Настройки", "Здесь можно изменить оформление, настроить обложки и снова запустить инструкцию.")
}

internal class PlayerGuide {
    private var steps by mutableStateOf<List<Hint>>(emptyList())
    val emptyLibrary get() = Hint.RECORD !in steps
    var index by mutableIntStateOf(-1)
        private set
    val current get() = steps.getOrNull(index)
    val count get() = steps.size
    var bounds by mutableStateOf<Rect?>(null)
    var automatic = false
        private set

    fun start(hasTracks: Boolean, firstLaunch: Boolean = false) {
        automatic = firstLaunch
        steps = if (hasTracks) Hint.entries else listOf(Hint.FEED, Hint.SEARCH, Hint.EQ, Hint.VOLUME, Hint.SETTINGS)
        move(0)
    }
    fun move(next: Int) {
        bounds = null
        index = if (next in steps.indices) next else -1
    }
}

// Only the highlighted control needs a layout listener, and only during the tour.
internal fun Modifier.guideTarget(m: PlayerModel, hint: Hint, active: Boolean = true): Modifier {
    if (!active || m.guide.current != hint) return this
    return onGloballyPositioned {
        if (m.guide.current == hint) m.guide.bounds = it.boundsInRoot()
    }
}

@Composable
internal fun GuideOverlay(guide: PlayerGuide, classic: Boolean) {
    val step = guide.current ?: return
    val p = LocalPalette.current
    val index = guide.index
    val emptyFeed = step == Hint.FEED && guide.emptyLibrary
    val target = guide.bounds
    BackHandler { guide.move(index - 1) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val below = target == null || target.center.y < constraints.maxHeight / 2f
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        }) {
            val shade = Color.Black.copy(alpha = .73f)
            if (target == null || target.isEmpty) drawRect(shade)
            else {
                val area = target.inflate(4.dp.toPx())
                val radius = CornerRadius(18.dp.toPx())
                val path = Path().apply { addRoundRect(RoundRect(area, radius)) }
                clipPath(path, ClipOp.Difference) { drawRect(shade) }
                drawPath(path, p.accent, style = Stroke(2.dp.toPx()))
            }
        }
        key(step) {
            val entry = remember { Animatable(0f) }
            LaunchedEffect(Unit) { entry.animateTo(1f, tween(210)) }
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier.align(if (below) Alignment.BottomCenter else Alignment.TopCenter)
                    .safeDrawingPadding().padding(end = if (classic && step == Hint.VOLUME) 56.dp else 0.dp).padding(16.dp).widthIn(max = 420.dp).fillMaxWidth()
                    .graphicsLayer {
                        alpha = entry.value
                        translationY = (1f - entry.value) * (if (below) 14.dp.toPx() else -14.dp.toPx())
                    }
                    .background(p.surface.copy(alpha = 1f), shape)
                    .border(1.dp, p.accent.copy(alpha = .5f), shape)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Шаг ${index + 1} из ${guide.count}", color = p.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { guide.move(-1) }) { Text(if (guide.automatic) "Пропустить" else "Закрыть") }
                }
                Text(if (emptyFeed) "Первая песня" else step.title, color = p.textLight, fontSize = 21.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(if (classic && step == Hint.VOLUME) "Ведите пальцем вверх или вниз по шкале справа, чтобы менять громкость музыки."
                    else if (emptyFeed) "Нажмите «Загрузить треки», чтобы добавить музыку с устройства. После загрузки листайте песни вверх и вниз." else step.body,
                    color = p.textSoft, fontSize = 15.sp, lineHeight = 21.sp)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) TextButton(onClick = { guide.move(index - 1) }) { Text("Назад") }
                    Spacer(Modifier.width(10.dp))
                    GnomPrimaryButton(if (index + 1 == guide.count) "Готово" else "Далее", { guide.move(index + 1) })
                }
            }
        }
    }
}
