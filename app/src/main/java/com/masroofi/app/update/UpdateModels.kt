package com.masroofi.app.update

import kotlinx.serialization.Serializable
import java.net.URI

/** What the release feed (releases/latest.json in the app's own GitHub repository) says about the newest build. */
@Serializable
data class UpdateInfo(
    val versionCode: Int,
    val versionName: String,
    /** file name or full URL of the APK; must live in this app's repository */
    val apkUrl: String,
    /** SHA-256 of the APK, lower-case hex: the download is rejected if it does not match */
    val sha256: String,
    val sizeBytes: Long = 0,
    val notes: List<String> = emptyList()
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val versionName: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val percent: Int) : UpdateState
    /** Android must first be told that this app may install updates ("install unknown apps") */
    data class NeedPermission(val info: UpdateInfo) : UpdateState
    /** [needsTap]: Android is waiting for the person to confirm; the app keeps the confirm screen so it can be reopened */
    data class Installing(val info: UpdateInfo, val needsTap: Boolean = false) : UpdateState
    data class Failed(val message: String, val info: UpdateInfo? = null) : UpdateState
}

/**
 * The only network rule in the whole app. Updates are fetched from ONE fixed host and path prefix over HTTPS, with no query
 * string, no credentials and no redirects, and nothing about the user or the device is ever sent.
 */
object UpdatePolicy {
    const val HOST = "raw.githubusercontent.com"
    const val REPO_PREFIX = "/AliHasan122519/MASROOFI/"
    const val BRANCH = "ccr-7851ed75-m6r3a4"
    const val FEED_URL = "https://$HOST$REPO_PREFIX$BRANCH/releases/latest.json"
    const val MAX_FEED_BYTES = 64 * 1024L
    const val MAX_APK_BYTES = 60L * 1024 * 1024

    fun isAllowed(url: String, mustEndWith: String? = null): Boolean = runCatching {
        val u = URI(url)
        u.scheme == "https" && u.host == HOST && (u.port == -1 || u.port == 443) && u.userInfo == null &&
            u.rawQuery == null && u.rawFragment == null && (u.rawPath ?: "").startsWith(REPO_PREFIX) && !(u.rawPath ?: "").contains("..") && '%' !in (u.rawPath ?: "") &&
            (mustEndWith == null || u.rawPath.endsWith(mustEndWith))
    }.getOrDefault(false)

    /** apkUrl may be a bare file name living next to the feed */
    fun resolveApk(info: UpdateInfo): String =
        if (info.apkUrl.startsWith("https://")) info.apkUrl else "https://$HOST$REPO_PREFIX$BRANCH/releases/${info.apkUrl}"

    fun validate(info: UpdateInfo): String? = when {
        info.versionCode <= 0 -> "ملف التحديث غير صالح"
        !Regex("[0-9a-f]{64}").matches(info.sha256) -> "بصمة التحديث غير صالحة"
        !isAllowed(resolveApk(info), ".apk") -> "مصدر التحديث غير مسموح"
        info.sizeBytes < 0 || info.sizeBytes > MAX_APK_BYTES -> "حجم التحديث غير معقول"
        else -> null
    }
}
