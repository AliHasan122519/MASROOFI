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
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    private var confirmIntent: Intent? = null
    private var sessionId: Int = -1
    private var installingSince = 0L
    private val busy = AtomicBoolean(false)

    companion object {
        const val CHECK_INTERVAL_MS = 10L * 60 * 1000
        const val INSTALL_TIMEOUT_MS = 3L * 60 * 1000
        const val KEY_LAST_CHECK = "update_last_check"
        const val KEY_PENDING = "update_pending"
        fun installedVersionCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).let { if (Build.VERSION.SDK_INT >= 28) it.longVersionCode else @Suppress("DEPRECATION") it.versionCode.toLong() }
        fun installedVersionName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"
        fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").let { md -> f.inputStream().use { i -> val b = ByteArray(16 * 1024); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }; md.digest().joinToString("") { "%02x".format(it) } }
    }

    private fun isBusy() = _state.value is UpdateState.Downloading || _state.value is UpdateState.Installing || _state.value is UpdateState.NeedPermission

    /** Called when the app opens: shows an update found earlier without asking the network again, then at most one check every 10 minutes (so a new version is offered the moment the app is opened). */
    suspend fun autoCheckIfDue() {
        restorePending()
        val last = settings?.getLong(KEY_LAST_CHECK, 0L) ?: 0L
        if (clock() - last < CHECK_INTERVAL_MS) return
        check(silent = true)
    }

    /** An update that was offered before the app was closed stays offered (it is re-validated, never trusted blindly). */
    private suspend fun restorePending() {
        if (_state.value !is UpdateState.Idle) return
        val raw = settings?.get(KEY_PENDING) ?: return
        val info = runCatching { json.decodeFromString<UpdateInfo>(raw) }.getOrNull()
        if (info == null || UpdatePolicy.validate(info) != null || info.versionCode <= installedCode()) { settings?.put(KEY_PENDING, ""); return }
        if (_state.value is UpdateState.Idle) _state.value = UpdateState.Available(info)
    }

    suspend fun check(silent: Boolean = false) {
        if (isBusy()) return
        if (!silent) _state.value = UpdateState.Checking
        try {
            val info = withContext(Dispatchers.IO) { json.decodeFromString<UpdateInfo>(transport.getBytes(UpdatePolicy.FEED_URL, UpdatePolicy.MAX_FEED_BYTES).decodeToString()) }
            settings?.put(KEY_LAST_CHECK, clock().toString())
            UpdatePolicy.validate(info)?.let { throw IllegalStateException(it) }
            val newer = info.versionCode > installedCode()
            settings?.put(KEY_PENDING, if (newer) json.encodeToString(UpdateInfo.serializer(), info) else "")
            // the person may have started the update while this check was still running: never overwrite that
            if (!isBusy()) _state.value = if (newer) UpdateState.Available(info) else UpdateState.UpToDate(installedName())
        } catch (e: CancellationException) {
            if (_state.value is UpdateState.Checking) _state.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            if (isBusy()) return
            if (!silent) _state.value = UpdateState.Failed(explain(e)) else if (_state.value is UpdateState.Checking) _state.value = UpdateState.Idle
        }
    }

    /** Download, verify, then install (or ask for the one-time "install unknown apps" switch). */
    suspend fun update(info: UpdateInfo) {
        if (!busy.compareAndSet(false, true)) return          // a double tap must not start a second download
        try {
            UpdatePolicy.validate(info)?.let { _state.value = UpdateState.Failed(it, info); return }
            _state.value = UpdateState.Downloading(info, 0)
            try {
                val f = withContext<Pair<String?, File?>>(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "updates").apply { mkdirs() }
                    val target = File(dir, "masroofi-${info.versionCode}.apk")
                    dir.listFiles()?.filter { it != target }?.forEach { it.delete() }
                    // a verified copy left by an earlier attempt (e.g. the app was closed during the permission screen) is reused
                    val cached = target.exists() && sha256(target) == info.sha256
                    if (!cached) {
                        target.delete()
                        transport.download(UpdatePolicy.resolveApk(info), target, UpdatePolicy.MAX_APK_BYTES) { p -> _state.value = UpdateState.Downloading(info, p) }
                        if (sha256(target) != info.sha256) { target.delete(); return@withContext "الملف المنزَّل لا يطابق بصمة التحديث، أُلغي التثبيت حفاظًا على أمانك" to null }
                    }
                    verifyArchive(target, info)?.let { target.delete(); return@withContext it to null }
                    null to target
                }
                f.first?.let { _state.value = UpdateState.Failed(it, info); return }
                downloaded = f.second
                withContext(Dispatchers.IO) { installOrAsk(info) }
            } catch (e: CancellationException) {
                _state.value = UpdateState.Available(info)       // the screen was left mid-download: offer it again, never an English error
                throw e
            } catch (e: Exception) { _state.value = UpdateState.Failed(explain(e), info) }
        } finally { busy.set(false) }
    }

    /** Called when the person comes back to the app: continues after the permission screen, reopens a lost confirm screen, ends a stuck install. */
    fun resumeInstall() {
        when (val st = _state.value) {
            is UpdateState.NeedPermission -> if (downloaded != null) installOrAsk(st.info)
            is UpdateState.Installing -> when {
                confirmIntent != null -> showConfirm()
                clock() - installingSince > INSTALL_TIMEOUT_MS -> { abandon(); _state.value = UpdateState.Failed("لم يكتمل التثبيت. جرّب مرة أخرى", st.info) }
            }
            else -> {}
        }
    }

    fun isCurrentSession(id: Int): Boolean = sessionId >= 0 && id == sessionId

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    /** The system asked for the person's confirmation; keep its screen so a blocked launch can be repeated from a button. */
    fun onConfirmNeeded(intent: Intent) {
        confirmIntent = intent
        val info = (_state.value as? UpdateState.Installing)?.info ?: return
        _state.value = UpdateState.Installing(info, needsTap = true)
        showConfirm()
    }

    fun showConfirm() {
        val i = confirmIntent ?: return
        runCatching { context.startActivity(Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun abandon() {
        if (sessionId >= 0) runCatching { context.packageManager.packageInstaller.abandonSession(sessionId) }
        sessionId = -1; confirmIntent = null
    }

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
            sessionId = id
            try {
                installer.openSession(id).use { s ->
                    // the bytes handed to Android are hashed while they are copied, so a file swapped after the first check is caught
                    val md = MessageDigest.getInstance("SHA-256")
                    f.inputStream().use { i -> s.openWrite("masroofi.apk", 0, f.length()).use { o -> java.security.DigestInputStream(i, md).copyTo(o); s.fsync(o) } }
                    if (md.digest().joinToString("") { "%02x".format(it) } != info.sha256) { abandon(); f.delete(); _state.value = UpdateState.Failed("تغيّر ملف التحديث قبل التثبيت، أُلغي حفاظًا على أمانك", info); return }
                    val pi = PendingIntent.getBroadcast(context, id, Intent(context, UpdateInstallReceiver::class.java).setAction(UpdateInstallReceiver.ACTION).setPackage(context.packageName), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
                    installingSince = clock()
                    _state.value = UpdateState.Installing(info)
                    s.commit(pi.intentSender)
                }
            } catch (e: Exception) { abandon(); throw e }
        } catch (e: Exception) { _state.value = UpdateState.Failed(explain(e), info) }
    }

    /** Result from Android's installer (via [UpdateInstallReceiver]). */
    fun onInstallResult(status: Int, message: String?) {
        val info = (_state.value as? UpdateState.Installing)?.info
        confirmIntent = null; sessionId = -1
        when (status) {
            PackageInstaller.STATUS_SUCCESS -> { _state.value = UpdateState.Idle; cleanup() }
            PackageInstaller.STATUS_FAILURE_ABORTED -> _state.value = UpdateState.Failed("أُلغي التثبيت", info)
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                _state.value = UpdateState.Failed("رفض أندرويد هذا التحديث: النسخة الجديدة لا تتوافق مع المثبتة (توقيع مختلف أو جهاز غير مدعوم). لا تحذف التطبيق قبل أن تأخذ نسخة احتياطية من الإعدادات، فحذفه يمسح كل بياناتك.", info)
            PackageInstaller.STATUS_FAILURE_STORAGE -> _state.value = UpdateState.Failed("مساحة التخزين غير كافية للتحديث. حرّر مساحة وأعد المحاولة.", info)
            PackageInstaller.STATUS_FAILURE_BLOCKED -> _state.value = UpdateState.Failed("حظر النظام أو إعدادات الأمان هذا التثبيت.", info)
            PackageInstaller.STATUS_FAILURE_INVALID -> _state.value = UpdateState.Failed("ملف التحديث غير صالح.", info)
            else -> _state.value = UpdateState.Failed("تعذّر التثبيت. أعد المحاولة بعد قليل.", info)
        }
    }

    private fun cleanup() { runCatching { File(context.cacheDir, "updates").listFiles()?.forEach { it.delete() } }; downloaded = null }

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
