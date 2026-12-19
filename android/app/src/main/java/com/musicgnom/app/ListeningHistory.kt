package com.musicgnom.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executors

internal data class History(val days: Map<LocalDate, Long>, val plays: Map<String, Int>)

internal fun splitDays(end: Long, millis: Long, zone: ZoneId): Map<LocalDate, Long> {
    val result = mutableMapOf<LocalDate, Long>()
    var cursor = end - millis
    while (cursor < end) {
        val day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()
        val next = minOf(end, day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        result[day] = next - cursor
        cursor = next
    }
    return result
}

internal fun listeningTime(seconds: Long, hours: Boolean): String {
    val minutes = seconds / 60
    val time = if (hours) "${minutes / 60} ч ${minutes % 60} мин" else "$minutes мин"
    return "$time ${seconds % 60} с"
}

internal fun chartTime(millis: Long, hours: Boolean): String {
    val minutes = millis / 60_000
    return if (hours) "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}" else minutes.toString()
}

internal enum class PeriodChoice(val label: String) {
    TODAY("День"), WEEK("Неделя"), MONTH("Месяц"), ALL("Всё время");
    fun start(day: LocalDate): LocalDate? = when (this) {
        TODAY -> day
        WEEK -> day.minusDays(6)
        MONTH -> day.minusMonths(1).plusDays(1)
        ALL -> null
    }
}

internal object ListeningHistory {
    val revision = androidx.compose.runtime.mutableIntStateOf(0)
    private val worker = Executors.newSingleThreadExecutor()
    private val dispatcher = worker.asCoroutineDispatcher()
    private var helper: SQLiteOpenHelper? = null
    private fun db(context: Context): SQLiteDatabase {
        if (helper == null) helper = object : SQLiteOpenHelper(context.applicationContext, "listens.db", null, 1) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL("CREATE TABLE history(day TEXT, track TEXT, ms INTEGER, plays INTEGER, PRIMARY KEY(day,track))")
            }
            override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) = Unit
        }
        return helper!!.writableDatabase
    }

    @JvmStatic fun record(context: Context, track: String, delta: Long, counted: Boolean) {
        val app = context.applicationContext
        val end = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        worker.execute {
            try {
                val data = db(app)
                val parts = splitDays(end, delta, zone)
                data.beginTransaction()
                try {
                    for ((date, millis) in parts) {
                        val day = date.toString()
                        val plays = if (counted && date == parts.keys.last()) 1 else 0
                        data.execSQL("INSERT OR IGNORE INTO history VALUES(?,?,0,0)", arrayOf(day, track))
                        data.execSQL("UPDATE history SET ms=ms+?, plays=plays+? WHERE day=? AND track=?",
                            arrayOf(millis, plays, day, track))
                    }
                    data.setTransactionSuccessful()
                } finally { data.endTransaction() }
            } catch (e: android.database.SQLException) {
                android.util.Log.w("ListeningHistory", "Could not save listening interval", e)
            }
        }
        revision.intValue++
    }

    suspend fun read(context: Context, from: LocalDate?, today: LocalDate): History = withContext(dispatcher) {
        val days = mutableMapOf<LocalDate, Long>()
        val plays = mutableMapOf<String, Int>()
        val args = arrayOf(from?.toString() ?: "0001-01-01", today.toString())
        val data = db(context)
        data.rawQuery("SELECT day,SUM(ms) FROM history WHERE day BETWEEN ? AND ? GROUP BY day", args).use {
            while (it.moveToNext()) days[LocalDate.parse(it.getString(0))] = it.getLong(1)
        }
        if (from != null) data.rawQuery("SELECT track,SUM(plays) FROM history WHERE day BETWEEN ? AND ? GROUP BY track HAVING SUM(plays)>0", args).use {
            while (it.moveToNext()) plays[it.getString(0)] = it.getInt(1)
        }
        History(days, plays)
    }
}
