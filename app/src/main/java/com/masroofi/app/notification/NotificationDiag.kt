package com.masroofi.app.notification

import android.content.Context

/**
 * A tiny on-device record of "which app sent a notification with digits and what the app did with it". It stores NO text, only the
 * app id, the time and the verdict, so the user can see why a bank message was not picked up and fix it in one tap.
 */
object NotificationDiag {
    enum class Verdict(val label: String) {
        RECORDED("قرأه التطبيق"),
        UNKNOWN_APP("تطبيق غير مراقَب"),
        LISTENING_OFF("القراءة متوقفة"),
        SMS_NOT_BANK("رسالة ليست من بنك معروف"),
        NOT_FINANCIAL("لم يُفهم كعملية مالية")
    }
    data class Entry(val pkg: String, val time: Long, val verdict: Verdict, val count: Int)

    private const val PREFS = "masroofi_diag"
    private const val MAX = 25
    private val lock = Any()

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun record(c: Context, pkg: String, verdict: Verdict, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        val list = recent(c).toMutableList()
        val old = list.firstOrNull { it.pkg == pkg }
        list.removeAll { it.pkg == pkg }
        list.add(0, Entry(pkg, now, verdict, (old?.count ?: 0) + 1))
        write(c, list.take(MAX))
    }

    fun recent(c: Context): List<Entry> = (prefs(c).getString("recent", null) ?: "").lineSequence().mapNotNull { line ->
        val p = line.split("|")
        if (p.size != 4) return@mapNotNull null
        Entry(p[0], p[1].toLongOrNull() ?: return@mapNotNull null, runCatching { Verdict.valueOf(p[2]) }.getOrNull() ?: return@mapNotNull null, p[3].toIntOrNull() ?: 1)
    }.toList()

    private fun write(c: Context, l: List<Entry>) { prefs(c).edit().putString("recent", l.joinToString("\n") { "${it.pkg}|${it.time}|${it.verdict.name}|${it.count}" }).apply() }

    fun connected(c: Context, now: Long = System.currentTimeMillis()) { prefs(c).edit().putLong("connected_at", now).apply() }
    fun lastConnected(c: Context): Long = prefs(c).getLong("connected_at", 0L)
    fun clear(c: Context) { prefs(c).edit().remove("recent").apply() }
}
