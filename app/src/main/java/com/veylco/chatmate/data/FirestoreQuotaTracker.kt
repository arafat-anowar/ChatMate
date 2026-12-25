package com.veylco.chatmate.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class QuotaSnapshot(
    val dayKey: String = "",
    val reads: Int = 0,
    val writes: Int = 0,
    val deletes: Int = 0
) {
    val readsPct: Float get() = (reads.toFloat() / FirestoreQuotaTracker.FREE_READS_PER_DAY) * 100f
    val writesPct: Float get() = (writes.toFloat() / FirestoreQuotaTracker.FREE_WRITES_PER_DAY) * 100f
    val deletesPct: Float get() = (deletes.toFloat() / FirestoreQuotaTracker.FREE_DELETES_PER_DAY) * 100f

    val isWarning: Boolean
        get() = readsPct >= 70f || writesPct >= 70f || deletesPct >= 70f

    val summaryLine: String
        get() = "R: $reads/50k (${"%.1f".format(Locale.US, readsPct)}%) · " +
            "W: $writes/20k (${"%.1f".format(Locale.US, writesPct)}%) · " +
            "D: $deletes/20k (${"%.1f".format(Locale.US, deletesPct)}%)"
}

/**
 * Lightweight client-side debug counter for daily Firestore reads/writes/deletes (UTC day).
 * Warns automatically when any metric reaches 70% of Firebase Spark free-tier limits.
 */
class FirestoreQuotaTracker(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _snapshot = MutableStateFlow(load())
    val snapshot: StateFlow<QuotaSnapshot> = _snapshot.asStateFlow()

    @Synchronized
    fun recordReads(count: Int = 1) {
        if (count <= 0) return
        val cur = load()
        save(cur.copy(reads = cur.reads + count))
    }

    @Synchronized
    fun recordWrites(count: Int = 1) {
        if (count <= 0) return
        val cur = load()
        save(cur.copy(writes = cur.writes + count))
    }

    @Synchronized
    fun recordDeletes(count: Int = 1) {
        if (count <= 0) return
        val cur = load()
        save(cur.copy(deletes = cur.deletes + count))
    }

    @Synchronized
    fun resetToday() {
        save(QuotaSnapshot(dayKey = todayKey()))
    }

    private fun load(): QuotaSnapshot {
        val today = todayKey()
        val storedDay = prefs.getString(KEY_DAY, "")
        if (storedDay != today) {
            return QuotaSnapshot(dayKey = today)
        }
        return QuotaSnapshot(
            dayKey = today,
            reads = prefs.getInt(KEY_READS, 0),
            writes = prefs.getInt(KEY_WRITES, 0),
            deletes = prefs.getInt(KEY_DELETES, 0)
        )
    }

    private fun save(next: QuotaSnapshot) {
        prefs.edit()
            .putString(KEY_DAY, next.dayKey)
            .putInt(KEY_READS, next.reads)
            .putInt(KEY_WRITES, next.writes)
            .putInt(KEY_DELETES, next.deletes)
            .apply()
        _snapshot.value = next
    }

    private fun todayKey(): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date())
    }

    companion object {
        private const val PREFS_NAME = "chatmate_firestore_quota"
        private const val KEY_DAY = "utc_day"
        private const val KEY_READS = "reads"
        private const val KEY_WRITES = "writes"
        private const val KEY_DELETES = "deletes"

        const val FREE_READS_PER_DAY = 50_000
        const val FREE_WRITES_PER_DAY = 20_000
        const val FREE_DELETES_PER_DAY = 20_000
    }
}
