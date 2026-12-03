package com.masroofi.app.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.masroofi.app.data.repo.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

/**
 * In-app update: look at the feed, show "update available", and on the person's tap download -> verify -> hand the APK to
 * Android's own installer. Android itself refuses any APK not signed with the same key as the installed app, and the person
 * confirms in the system dialog; the app can never install silently or touch the card/bank side.
 * Nothing runs in the background: checks happen only while the app is open.
 */
class UpdateService(
    private val context: Context,
    private val settings: SettingsRepository?,
    private val transport: UpdateTransport = HttpsTransport(),
    private val installedCode: () -> Long = { installedVersionCode(context) },
    private val installedName: () -> String = { installedVersionName(context) },
    private val clock: () -> Long = System::currentTimeMillis
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }
    private var downloaded: File? = null

    companion object {
        const val CHECK_INTERVAL_MS = 12L * 60 * 60 * 1000
        const val KEY_LAST_CHECK = "update_last_check"
        fun installedVersionCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
        fun installedVersionName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"
        fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").let { md -> f.inputStream().use { i -> val b = ByteArray(16 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }; md.digest().joinToString("") { "%02x".format(it) } }
    }

    /** Called when the app opens: at most one check per 12 hours, silent on failure. */
    suspend fun autoCheckIfDue() {
        val last = settings?.getLong(KEY_LAST_CHECK, 0L) ?: 0L
        if (clock() - last < CHECK_INTERVAL_MS) return
        check(silent = true)
    }

    suspend fun check(silent: Boolean = false) {
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.Installing) return
        if (!silent) _state.value = UpdateState.Checking
        try {
            val info = json.decodeFromString<UpdateInfo>(transport.getBytes(UpdatePolicy.FEED_URL, UpdatePolicy.MAX_FEED_BYTES).decodeToString())
            settings?.put(KEY_LAST_CHECK, clock().toString())
            UpdatePolicy.validate(info)?.let { throw IllegalStateException(it) }
            _state.value = if (info.versionCode > installedCode()) UpdateState.Available(info) else UpdateState.UpToDate(installedName())
        } catch (e: Exception) {
            if (!silent) _state.value = UpdateState.Failed(explain(e)) else if (_state.value is UpdateState.Checking) _state.value = UpdateState.Idle
        }
    }

    /** Download, verify, then install (or ask for the one-time "install unknown apps" switch). */
    suspend fun update(info: UpdateInfo) {
        UpdatePolicy.validate(info)?.let { _state.value = UpdateState.Failed(it, info); return }
        _state.value = UpdateState.Downloading(info, 0)
        try {
            val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val f = File(dir, "masroofi-${info.versionCode}.apk")
            transport.download(UpdatePolicy.resolveApk(info), f, UpdatePolicy.MAX_APK_BYTES) { p -> _state.value = UpdateState.Downloading(info, p) }
            if (sha256(f) != info.sha256) { f.delete(); _state.value = UpdateState.Failed("الملف المنزَّل لا يطابق بصمة التحديث، أُلغي التثبيت حفاظًا على أمانك", info); return }
            verifyArchive(f, info)?.let { f.delete(); _state.value = UpdateState.Failed(it, info); return }
            downloaded = f
            installOrAsk(info)
        } catch (e: Exception) { _state.value = UpdateState.Failed(explain(e), info) }
    }

    /** Called when the person comes back from the "install unknown apps" screen. */
    fun resumeInstall() { (_state.value as? UpdateState.NeedPermission)?.let { installOrAsk(it.info) } }

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    private fun installOrAsk(info: UpdateInfo) {
        val f = downloaded ?: return
        if (!canInstall()) { _state.value = UpdateState.NeedPermission(info); return }
        try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            val id = installer.createSession(params)
            installer.openSession(id).use { s ->
                f.inputStream().use { i -> s.openWrite("masroofi.apk", 0, f.length()).use { o -> i.copyTo(o); s.fsync(o) } }
                val pi = PendingIntent.getBroadcast(context, id, Intent(context, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                s.commit(pi.intentSender)
            }
            _state.value = UpdateState.Installing(info)
        } catch (e: Exception) { _state.value = UpdateState.Failed(explain(e), info) }
    }

    /** Result from Android's installer (via [UpdateInstallReceiver]). */
    fun onInstallResult(status: Int, message: String?) {
        val info = (_state.value as? UpdateState.Installing)?.info
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> _state.value = UpdateState.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = UpdateState.Failed("أُلغي التثبيت", info)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _state.value = UpdateState.Failed("تعذّر التحديث: التوقيع يختلف عن النسخة المثبتة. احذف التطبيق ثم ثبّت النسخة الجديدة يدويًا (سجلّك محلي على الجهاز).", info)
            else -> _state.value = UpdateState.Failed("تعذّر التثبيت" + (message?.let { ": $it" } ?: ""), info)
        }
    }

    private fun verifyArchive(f: File, info: UpdateInfo): String? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0
        val pkg = pm.getPackageArchiveInfo(f.absolutePath, flags) ?: return "ملف التحديث تالف"
        if (pkg.packageName != context.packageName) return "الملف ليس تحديثاً لهذا التطبيق"
        val code = if (Build.VERSION.SDK_INT >= 28) pkg.longVersionCode else @Suppress("DEPRECATION") pkg.versionCode.toLong()
        if (code != info.versionCode.toLong()) return "رقم إصدار الملف لا يطابق المعلن"
        if (code <= installedCode()) return "هذا الإصدار ليس أحدث من المثبت"
        return null
    }

    private fun explain(e: Exception) = when {
        e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.net.ConnectException -> "تعذّر الاتصال بالإنترنت"
        e is kotlinx.serialization.SerializationException -> "ملف التحديث غير مفهوم"
        e.message?.startsWith("HTTP 404") == true -> "لا يوجد ملف تحديث منشور بعد"
        e is IllegalStateException && e.message?.startsWith("HTTP") != true -> e.message ?: "تعذّر التحديث"
        else -> "تعذّر التحديث (${e.message ?: e::class.simpleName})"
    }
}
