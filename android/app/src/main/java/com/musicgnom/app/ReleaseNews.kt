package com.musicgnom.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val NEWS_VERSION = "last_news_version"

// Version zero on an existing installation means it predates the news banner.
internal fun shouldShowNews(firstLaunch: Boolean, seen: Int, installed: Int) =
    !firstLaunch && installed > seen

// Ship the copy with the APK so it always describes the installed build, even offline.
private const val overview = "Караоке проверяет начало каждой строки. В настройках можно отключить цветовую подсветку."
private val releaseHighlights = listOf(
    "Караоке" to "Произнесённые слова остаются цветными до смены строки. В разделе «Воспроизведение» можно выбрать плавную заливку.",
    "Синхронизация строк" to "Плеер анализирует вокал на устройстве и уточняет время строк в обе стороны. Если начало фразы неразличимо, используются метки текста.",
    "Темп" to "Плеер учитывает длительность записи и метки LRC. Если в файле отмечены только строки, темп внутри фразы рассчитывается приблизительно.",
    "Синхронизация" to "Нажмите на часы. Если текст спешит, выберите «Позже», если отстаёт — «Раньше». Нажмите на число для сброса.",
    "Обложка" to "Нажмите на значок картинки слева вверху, чтобы вернуться к обложке.",
    "Поиск текста" to "Если LRCLIB не нашёл подходящий вариант, караоке проверит KuGou и NetEase. Сначала плеер проверяет локальные LRC.",
    "Перевод" to "Если есть русский перевод, он появится над английским текстом. Свой LRC можно добавить через «Русский перевод» в меню трека.",
    "Альбомы" to "Слева всегда расположены «Часто слушаю», «Загрузки» и «Лайки». Остальные альбомы упорядочены по прослушиваниям или вручную.",
    "Жесты" to "Потяните верхнюю полоску вниз, чтобы закрыть настройки или выйти из полноэкранного режима.",
    "Сетка" to "При 16 обложках в ряд плеер загружает всю очередь в фоне и сохраняет миниатюры до увеличения карточек.",
    "Громкость" to "После отпускания ползунка плеер сохраняет выбранный процент между системными ступенями.",
    "Избранное" to "Нажмите на сердце в любом виджете. Розовый цвет показывает, что трек уже в избранном.",
    "Обложки" to "Сводите пальцы для перехода к 2, 4, 8 и 16 обложкам в ряд. Чтобы увеличить обложки, разведите пальцы.",
    "Поделиться" to "Копия трека на выбранной скорости сохраняет название и доступную обложку. Telegram откроется без текстовой подписи.",
    "Папки для MP3" to "В «Медиатеке» выберите папки и запустите поиск. Автодобавление учитывает тот же выбор.",
    "Настройки" to "Проведите вверх по заголовку или в конце раздела, чтобы вернуться к списку.",
    "Плейлисты" to "Чтобы добавить файлы с телефона, потяните плейлист вниз и откройте его настройки.",
    "Интерфейс" to "Режим с колесом временно отключён. Плеер использует прежнее оформление.",
)

@Composable
internal fun BoxScope.NewsBanner(m: PlayerModel) {
    val p = LocalPalette.current
    val entry = remember { Animatable(0f) }
    val close = {
        m.markNewsShown()
        m.newsVisible = false
    }
    BackHandler { close() }
    LaunchedEffect(Unit) {
        entry.animateTo(1f, tween(320))
        m.markNewsShown()
    }
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(12.dp)
            .widthIn(max = 440.dp).fillMaxWidth()
            .graphicsLayer {
                translationY = -(1f - entry.value) * size.height
                alpha = entry.value
            }
            .background(p.surface.copy(alpha = 1f), shape)
            .border(1.dp, p.accent.copy(alpha = .46f), shape)
            // Catch touches on blank parts of the banner above the player.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .semantics { paneTitle = "Что нового в GnomMusic" }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("GnomMusic " + BuildConfig.VERSION_NAME, fontSize = 12.sp, color = p.accent, fontWeight = FontWeight.Bold)
                Text("Что нового", fontSize = 21.sp, color = p.textLight, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = close, modifier = Modifier.semantics { contentDescription = "Закрыть обзор" }) {
                Text("×", fontSize = 26.sp, color = p.textSoft)
            }
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            Text(overview, color = p.textSoft, fontSize = 14.sp, lineHeight = 19.sp)
            for ((title, text) in releaseHighlights) {
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.padding(top = 7.dp).size(6.dp).background(p.accent, CircleShape))
                    Column {
                        Text(title, color = p.textLight, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Text(text, color = p.textSoft, fontSize = 14.sp, lineHeight = 19.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        GnomPrimaryButton("Понятно", close, Modifier.fillMaxWidth())
    }
}
