package com.musicgnom.app

import android.content.Context
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

internal class SupabaseSync(private val m: PlayerModel) {
    companion object {
        private const val BASE_URL = "https://kyuxkucivskoyrdwdihq.supabase.co"
        private const val API_KEY = "sb_publishable_EJdc0_tM_kaauudyDCh1og_Kj_z9gtD"
        private const val PREFS = "gnom_supabase_sync"
        private const val MAX_JSON_BYTES = 1_500_000
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }

    private val prefs = m.host.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()

    var emailInput by mutableStateOf(prefs.getString("email", "").orEmpty())
    var passwordInput by mutableStateOf("")
    var otpInput by mutableStateOf("")
    var awaitingOtp by mutableStateOf(false)
    var signedInEmail by mutableStateOf(prefs.getString("email", "").takeIf { !prefs.getString("refresh_token", "").isNullOrBlank() }.orEmpty())
    var autoSync by mutableStateOf(prefs.getBoolean("auto_sync", true))
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    var remoteSummary by mutableStateOf("")
    var confirmRestore by mutableStateOf(false)

    private var accessToken: String = prefs.getString("access_token", "").orEmpty()
    private var refreshToken: String = prefs.getString("refresh_token", "").orEmpty()
    private var expiresAtMs: Long = prefs.getLong("expires_at", 0L)
    private var userId: String = prefs.getString("user_id", "").orEmpty()
    private var autoJob: Job? = null

    val isSignedIn: Boolean get() = signedInEmail.isNotBlank() && refreshToken.isNotBlank() && userId.isNotBlank()

    private fun persistSession(email: String, uid: String, access: String, refresh: String, expiresInSec: Long) {
        signedInEmail = email
        emailInput = email
        userId = uid
        accessToken = access
        refreshToken = refresh
        expiresAtMs = System.currentTimeMillis() + expiresInSec * 1000L
        prefs.edit()
            .putString("email", email)
            .putString("user_id", uid)
            .putString("access_token", access)
            .putString("refresh_token", refresh)
            .putLong("expires_at", expiresAtMs)
            .apply()
    }

    private fun clearSession() {
        autoJob?.cancel()
        signedInEmail = ""
        userId = ""
        accessToken = ""
        refreshToken = ""
        expiresAtMs = 0L
        remoteSummary = ""
        confirmRestore = false
        prefs.edit()
            .remove("user_id")
            .remove("access_token")
            .remove("refresh_token")
            .remove("expires_at")
            .apply()
    }

    fun setAutoSyncEnabled(enabled: Boolean) {
        autoSync = enabled
        prefs.edit().putBoolean("auto_sync", enabled).apply()
        if (enabled && isSignedIn) scheduleAutoPush()
    }

    fun onStartup() {
        if (!isSignedIn) return
        m.scope.launch {
            runCatching { inspectRemote() }
        }
    }

    fun scheduleAutoPush() {
        if (!isSignedIn || !autoSync || !m.ready) return
        autoJob?.cancel()
        autoJob = m.scope.launch {
            delay(3500)
            runCatching { pushNowInternal(silent = true) }
        }
    }

    private fun parseAuthError(code: Int, raw: String): String {
        val obj = runCatching { JSONObject(raw) }.getOrNull()
        val msg = obj?.text("msg").orEmpty()
            .ifBlank { obj?.text("error_description").orEmpty() }
            .ifBlank { obj?.text("message").orEmpty() }
        val lower = msg.lowercase()
        return when {
            "invalid login credentials" in lower -> "Неверная почта или пароль"
            "email not confirmed" in lower -> "Почта не подтверждена — введите код из письма"
            "token has expired" in lower || "otp" in lower && "invalid" in lower -> "Неверный или истёкший код — запросите новый"
            "user already registered" in lower -> "Эта почта уже зарегистрирована — нажмите «Войти»"
            "password should be at least" in lower -> "Пароль должен быть не короче 6 символов"
            "unable to validate email" in lower || "invalid email" in lower -> "Проверьте корректность почты"
            "rate limit" in lower || code == 429 -> "Слишком много попыток — подождите минуту"
            "relation" in lower && "does not exist" in lower || code == 404 -> "Таблица user_backups ещё не создана в Supabase (выполните SQL-скрипт)"
            code == 401 || code == 403 -> "Нет доступа (HTTP $code). Проверьте вход и политики RLS."
            msg.isNotBlank() -> msg
            else -> "Ошибка сервера (HTTP $code)"
        }
    }

    private suspend fun executeJson(
        method: String,
        path: String,
        body: JSONObject? = null,
        bearer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
    ): Pair<Int, String> = withContext(Dispatchers.IO) {
        val rb = Request.Builder()
            .url(BASE_URL + path)
            .header("apikey", API_KEY)
            .header("Accept", "application/json")
        if (!bearer.isNullOrBlank()) rb.header("Authorization", "Bearer $bearer")
        extraHeaders.forEach { (k, v) -> rb.header(k, v) }
        val reqBody = body?.toString()?.toRequestBody(JSON_MEDIA)
        when (method) {
            "POST" -> rb.post(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
            "PATCH" -> rb.patch(reqBody ?: "{}".toRequestBody(JSON_MEDIA))
            else -> rb.get()
        }
        http.newCall(rb.build()).execute().use { resp ->
            resp.code to (resp.body?.string().orEmpty())
        }
    }

    private suspend fun ensureFreshToken(): String {
        if (accessToken.isNotBlank() && System.currentTimeMillis() < expiresAtMs - 60_000L) {
            return accessToken
        }
        if (refreshToken.isBlank()) error("Войдите в аккаунт заново")
        val (code, raw) = executeJson(
            method = "POST",
            path = "/auth/v1/token?grant_type=refresh_token",
            body = json("refresh_token" to refreshToken),
        )
        if (code !in 200..299) {
            if (code == 400 || code == 401) clearSession()
            error(parseAuthError(code, raw))
        }
        val obj = JSONObject(raw)
        val nextAccess = obj.text("access_token")
        val nextRefresh = obj.text("refresh_token").ifBlank { refreshToken }
        val expires = obj.optLong("expires_in", 3600L)
        val userObj = obj.optJSONObject("user")
        val uid = userObj?.text("id").orEmpty().ifBlank { userId }
        val em = userObj?.text("email").orEmpty().ifBlank { signedInEmail }
        if (nextAccess.isBlank() || uid.isBlank()) error("Не удалось обновить сессию")
        persistSession(em, uid, nextAccess, nextRefresh, expires)
        return nextAccess
    }

    fun signUp() {
        val email = emailInput.trim()
        val pass = passwordInput
        if (!email.contains("@") || !email.contains(".")) {
            status = "Введите корректный адрес почты"
            return
        }
        if (pass.length < 6) {
            status = "Пароль должен быть не короче 6 символов"
            return
        }
        if (busy) return
        busy = true
        status = "Регистрирую…"
        m.job {
            try {
                val (code, raw) = executeJson(
                    method = "POST",
                    path = "/auth/v1/signup",
                    body = json("email" to email, "password" to pass),
                )
                if (code !in 200..299) {
                    val lower = raw.lowercase()
                    if ("email not confirmed" in lower) {
                        awaitingOtp = true
                    }
                    error(parseAuthError(code, raw))
                }
                val obj = JSONObject(raw)
                val token = obj.text("access_token")
                val userObj = obj.optJSONObject("user") ?: obj
                val uid = userObj.text("id")
                if (token.isNotBlank() && uid.isNotBlank()) {
                    persistSession(email, uid, token, obj.text("refresh_token"), obj.optLong("expires_in", 3600L))
                    passwordInput = ""
                    awaitingOtp = false
                    otpInput = ""
                    status = "Аккаунт создан"
                    inspectRemote()
                    if (autoSync) pushNowInternal(silent = true)
                } else {
                    awaitingOtp = true
                    otpInput = ""
                    status = "Код отправлен на $email. Введите код из письма ниже."
                }
            } catch (e: Exception) {
                status = e.message ?: "Не удалось зарегистрироваться"
            } finally {
                busy = false
            }
        }
    }

    fun verifyOtp() {
        val email = emailInput.trim()
        val codeStr = otpInput.trim()
        if (codeStr.length < 6) {
            status = "Введите код из письма (обычно 6 цифр)"
            return
        }
        if (busy) return
        busy = true
        status = "Проверяю код…"
        m.job {
            try {
                var (code, raw) = executeJson(
                    method = "POST",
                    path = "/auth/v1/verify",
                    body = json("email" to email, "token" to codeStr, "type" to "signup"),
                )
                if (code !in 200..299) {
                    val retry = executeJson(
                        method = "POST",
                        path = "/auth/v1/verify",
                        body = json("email" to email, "token" to codeStr, "type" to "email"),
                    )
                    if (retry.first in 200..299) {
                        code = retry.first
                        raw = retry.second
                    }
                }
                if (code !in 200..299) error(parseAuthError(code, raw))
                val obj = JSONObject(raw)
                val token = obj.text("access_token")
                val refresh = obj.text("refresh_token")
                val uid = obj.optJSONObject("user")?.text("id").orEmpty()
                if (token.isBlank() || uid.isBlank()) error("Не удалось подтвердить вход")
                persistSession(email, uid, token, refresh, obj.optLong("expires_in", 3600L))
                passwordInput = ""
                otpInput = ""
                awaitingOtp = false
                status = "Почта подтверждена! Вход выполнен."
                inspectRemote()
                if (autoSync) pushNowInternal(silent = true)
            } catch (e: Exception) {
                status = e.message ?: "Неверный код"
            } finally {
                busy = false
            }
        }
    }

    fun resendOtp() {
        val email = emailInput.trim()
        if (!email.contains("@") || busy) return
        busy = true
        status = "Отправляю код повторно…"
        m.job {
            try {
                val (code, raw) = executeJson(
                    method = "POST",
                    path = "/auth/v1/resend",
                    body = json("type" to "signup", "email" to email),
                )
                if (code !in 200..299) error(parseAuthError(code, raw))
                status = "Новый код отправлен на $email"
            } catch (e: Exception) {
                status = e.message ?: "Не удалось отправить код"
            } finally {
                busy = false
            }
        }
    }

    fun cancelOtp() {
        awaitingOtp = false
        otpInput = ""
        status = ""
    }

    fun signIn() {
        val email = emailInput.trim()
        val pass = passwordInput
        if (!email.contains("@") || pass.isEmpty()) {
            status = "Введите почту и пароль"
            return
        }
        if (busy) return
        busy = true
        status = "Выполняю вход…"
        m.job {
            try {
                val (code, raw) = executeJson(
                    method = "POST",
                    path = "/auth/v1/token?grant_type=password",
                    body = json("email" to email, "password" to pass),
                )
                if (code !in 200..299) {
                    val lower = raw.lowercase()
                    if ("email not confirmed" in lower) {
                        awaitingOtp = true
                    }
                    error(parseAuthError(code, raw))
                }
                val obj = JSONObject(raw)
                val token = obj.text("access_token")
                val refresh = obj.text("refresh_token")
                val uid = obj.optJSONObject("user")?.text("id").orEmpty()
                if (token.isBlank() || uid.isBlank()) error("Не удалось получить токен входа")
                persistSession(email, uid, token, refresh, obj.optLong("expires_in", 3600L))
                passwordInput = ""
                status = "Вход выполнен"
                inspectRemote()
            } catch (e: Exception) {
                status = e.message ?: "Ошибка входа"
            } finally {
                busy = false
            }
        }
    }

    fun signOut() {
        if (busy) return
        busy = true
        m.job {
            try {
                if (accessToken.isNotBlank()) {
                    runCatching { executeJson("POST", "/auth/v1/logout", bearer = accessToken) }
                }
                clearSession()
                status = "Вы вышли из аккаунта"
            } finally {
                busy = false
            }
        }
    }

    private suspend fun inspectRemote() {
        val token = ensureFreshToken()
        val (code, raw) = executeJson(
            method = "GET",
            path = "/rest/v1/user_backups?user_id=eq.$userId&select=track_count,playlist_count,updated_at",
            bearer = token,
        )
        if (code !in 200..299) {
            remoteSummary = parseAuthError(code, raw)
            return
        }
        val rows = runCatching { JSONArray(raw).rows() }.getOrDefault(emptyList())
        val row = rows.firstOrNull()
        remoteSummary = if (row == null) {
            "В облаке ещё нет копии"
        } else {
            val pls = row.optInt("playlist_count", 0)
            val trs = row.optInt("track_count", 0)
            "В облаке · $pls плейлистов · $trs треков"
        }
    }

    private fun buildMetadataPayload(includeArt: Boolean): JSONObject {
        val lib = m.lib
        val tracksArr = JSONArray()
        for (song in lib.songs) {
            val fileName = song.path.substringAfterLast('/').substringAfterLast('\\')
            tracksArr.put(
                json(
                    "importKey" to song.key,
                    "title" to song.title,
                    "fileName" to fileName,
                    "duration" to song.seconds,
                )
            )
        }
        val mixesArr = JSONArray()
        for (mix in lib.mixes) {
            val art = if (includeArt && mix.art.length <= 200_000) mix.art.ifBlank { null } else null
            mixesArr.put(
                json(
                    "id" to mix.id,
                    "name" to mix.name,
                    "trackKeys" to JSONArray(mix.keys),
                    "customArt" to art,
                )
            )
        }
        return json(
            "version" to 2,
            "updatedAt" to System.currentTimeMillis(),
            "selectedPlaylistId" to lib.selected,
            "settings" to JSONObject(m.options.toString()),
            "playlists" to mixesArr,
            "tracks" to tracksArr,
        )
    }

    private suspend fun pushNowInternal(silent: Boolean) {
        val token = ensureFreshToken()
        var payload = withContext(Dispatchers.Default) { buildMetadataPayload(includeArt = true) }
        if (payload.toString().toByteArray(Charsets.UTF_8).size > MAX_JSON_BYTES) {
            payload = withContext(Dispatchers.Default) { buildMetadataPayload(includeArt = false) }
        }
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val body = json(
            "user_id" to userId,
            "payload" to payload,
            "track_count" to m.lib.songs.size,
            "playlist_count" to m.lib.mixes.size,
            "updated_at" to iso,
        )
        val (code, raw) = executeJson(
            method = "POST",
            path = "/rest/v1/user_backups?on_conflict=user_id",
            body = body,
            bearer = token,
            extraHeaders = mapOf("Prefer" to "resolution=merge-duplicates,return=minimal"),
        )
        if (code !in 200..299) error(parseAuthError(code, raw))
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        remoteSummary = "В облаке · ${m.lib.mixes.size} плейлистов · ${m.lib.songs.size} треков"
        status = "Сохранено в $timeFmt"
        if (!silent) m.toast("Метаданные сохранены в облако")
    }

    fun pushNow() {
        if (!isSignedIn || busy) return
        busy = true
        status = "Сохраняю метаданные…"
        m.job {
            try {
                pushNowInternal(silent = false)
            } catch (e: Exception) {
                status = e.message ?: "Не удалось сохранить"
            } finally {
                busy = false
            }
        }
    }

    fun restoreNow() {
        if (!isSignedIn || busy) return
        confirmRestore = false
        busy = true
        status = "Загружаю данные из облака…"
        m.job {
            try {
                val token = ensureFreshToken()
                val (code, raw) = executeJson(
                    method = "GET",
                    path = "/rest/v1/user_backups?user_id=eq.$userId&select=payload,track_count,playlist_count",
                    bearer = token,
                )
                if (code !in 200..299) {
                    val lower = raw.lowercase()
                    if ("email not confirmed" in lower) {
                        awaitingOtp = true
                    }
                    error(parseAuthError(code, raw))
                }
                val row = JSONArray(raw).rows().firstOrNull() ?: error("В облаке ещё нет сохранённой копии")
                val payload = row.optJSONObject("payload") ?: error("Повреждённые данные в облаке")

                // Persist cloud track index locally so even future MP3 scans auto-link into restored playlists & renames!
                val cloudTracks = payload.list("tracks")
                prefs.edit().putString("cloud_tracks", cloudTracks.toString()).apply()

                val linkedCount = m.applyCloudMetadata(payload, cloudTracks)
                val pls = payload.list("playlists").length()
                status = "Восстановлено плейлистов: $pls · связано треков: $linkedCount"
                remoteSummary = "В облаке · $pls плейлистов · ${cloudTracks.length()} треков"
                m.toast("Восстановлено: $pls плейлистов")
            } catch (e: Exception) {
                status = e.message ?: "Не удалось восстановить"
            } finally {
                busy = false
            }
        }
    }

    /** Returns saved cloud track entries (importKey, title, fileName) to auto-link newly scanned MP3s after reinstall. */
    fun savedCloudTracks(): List<JSONObject> = runCatching {
        val raw = prefs.getString("cloud_tracks", "[]") ?: "[]"
        JSONArray(raw).rows()
    }.getOrDefault(emptyList())
}
