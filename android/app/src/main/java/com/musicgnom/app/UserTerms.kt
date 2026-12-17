package com.musicgnom.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.security.MessageDigest

internal object UserTerms {
    @Volatile private var approved = false
    @Volatile private var document: String? = null

    fun text(context: Context): String = document ?: context.resources
        .openRawResource(R.raw.user_agreement).bufferedReader(Charsets.UTF_8)
        .use { it.readText() }.also { document = it }

    fun fingerprint(body: String): String {
        val normalized = body.replace("\r\n", "\n").trimEnd()
        return MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray())
            .joinToString("") { "%02x".format(it) }
    }

    private fun record(context: Context) = File(context.noBackupFilesDir, "accepted-terms")

    @JvmStatic fun accepted(context: Context): Boolean {
        if (approved) return true
        val file = record(context)
        return runCatching {
            file.isFile && file.readText().substringBefore(' ') == fingerprint(text(context))
        }.getOrDefault(false).also { if (it) approved = true }
    }

    fun accept(context: Context): Boolean = runCatching {
        record(context).writeText(fingerprint(text(context)) + " " + System.currentTimeMillis())
        approved = true
        true
    }.getOrDefault(false)
}

@Composable
internal fun FullTerms() {
    val context = LocalContext.current
    val body = remember { UserTerms.text(context) }
    val link = "https://github.com/xisscag-ops/GnomMusic/blob/v" +
        BuildConfig.VERSION_NAME + "/android/app/src/main/res/raw/user_agreement.txt"
    TextButton(onClick = {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)))
        } catch (_: android.content.ActivityNotFoundException) {
            Toast.makeText(context, "Браузер недоступен. Полный текст открыт ниже.", Toast.LENGTH_SHORT).show()
        }
    }) { Text("Открыть на GitHub ↗") }
    SelectionContainer {
        Text(body, fontSize = 15.sp, lineHeight = 22.sp)
    }
}

@Composable
internal fun TermsGate(onAccept: () -> Unit, onDecline: () -> Unit) {
    var full by rememberSaveable { mutableStateOf(false) }
    val accent = Color(0xFF72E9CE)
    val ink = Color(0xFF08211F)
    val light = Color(0xFFF1FAFA)
    val muted = Color(0xFFBFD2D6)
    BackHandler(enabled = full) { full = false }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, onPrimary = ink)) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF123934), Color(0xFF070F17))))
            .safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.widthIn(max = 530.dp).fillMaxWidth()
                    .background(Color(0xFF102127), RoundedCornerShape(26.dp))
                    .border(1.dp, accent.copy(alpha = .3f), RoundedCornerShape(26.dp)).padding(18.dp)
            ) {
                key(full) {
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                        Text("GnomMusic", color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(10.dp))
                        Text("Пользовательское соглашение", color = light, fontSize = 23.sp,
                            lineHeight = 28.sp, fontWeight = FontWeight.Bold)
                        if (full) {
                            CompositionLocalProvider(LocalContentColor provides light) { FullTerms() }
                        } else {
                            Spacer(Modifier.height(14.dp))
                            Text("Плеер бесплатен для личного использования. Используйте и передавайте только те записи и обложки, на которые у вас есть соответствующие права.",
                                color = muted, fontSize = 15.sp, lineHeight = 21.sp)
                            Spacer(Modifier.height(10.dp))
                            Text("Автор не гарантирует работу без сбоев. Ответственность за материалы, работу функций и возможные потери ограничена в пределах, разрешённых законом. Сохраняйте резервные копии.",
                                color = muted, fontSize = 15.sp, lineHeight = 21.sp)
                            Spacer(Modifier.height(10.dp))
                            Text("Поиск, обновления и облачные функции обращаются к внешним сервисам. Если вы отклоните условия, плеер закроется без удаления музыки.",
                                color = muted, fontSize = 15.sp, lineHeight = 21.sp)
                            TextButton(onClick = { full = true }) { Text("Прочитать полное соглашение") }
                        }
                    }
                }
                if (full) TextButton(onClick = { full = false }) { Text("Краткое описание") }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(6.dp), shape = RoundedCornerShape(15.dp)) { Text("Отклонить", color = light) }
                    Button(onClick = onAccept, modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(6.dp), shape = RoundedCornerShape(15.dp)) { Text("Принять") }
                }
            }
        }
    }
}
