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
private const val overview = "Включите «Цвета обложки» в настройках оформления. Пластинки, кнопки и виджет подстроятся под трек. Фон можно оставить автоматическим или выбрать серый, графитовый или чёрный."
private val releaseHighlights = listOf(
    "Статистика" to "Итог и график можно переключать между минутами и часами.",
    "Эквалайзер" to "Усиление отдельных частот меньше снижает общую громкость.",
    "Плейлисты" to "При сворачивании шторки верхний ряд раздвигается, а нижний поднимается на свободные места. В «Часто слушаю» видно число прослушиваний каждого трека.",
    "Оформление" to "В альтернативном интерфейсе появилось жидкое стекло. Название на развёрнутой карточке больше не прокручивается.",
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
