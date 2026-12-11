package cn.szzxai.sytime.android.core

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import cn.szzxai.sytime.android.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

data class AppUpdateRelease(
    val versionCode: Int,
    val versionName: String,
    val tag: String,
    val publishedAt: String,
    val notes: String,
    val requirement: String,
    val minSdk: Int,
    val downloadPath: String,
    val fileName: String,
    val sizeLabel: String,
    val sizeBytes: Long?,
    val sha256: String?,
    val minSupportedVersionCode: Int,
    val forceUpdate: Boolean,
) {
    val displayVersion: String
        get() = tag.ifBlank { if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName" }

    val displaySize: String
        get() = when {
            sizeBytes != null && sizeBytes > 0L -> AppUpdatePolicy.formatFileSize(sizeBytes)
            sizeLabel.isNotBlank() -> sizeLabel
            else -> ""
        }

    companion object {
        private val sha256Regex = Regex("^[0-9a-fA-F]{64}$")

        fun fromJson(json: JsonValue): AppUpdateRelease? {
            if (json.isNull) return null
            val versionCode = json["version_code"].int
            val versionName = json["version_name"].string.trim()
            val downloadPath = json["download_path"].string.trim()
            if (versionCode <= 0 || versionName.isEmpty()) return null
            if (!isSafeDownloadPath(downloadPath)) return null

            val rawSha = json["sha256"].string.trim().lowercase(Locale.ROOT)
            val sha256 = when {
                rawSha.isEmpty() -> null
                sha256Regex.matches(rawSha) -> rawSha
                else -> return null
            }

            val sizeBytesRaw = json["size_bytes"].long
            val sizeBytes = if (sizeBytesRaw > 0L) sizeBytesRaw else null
            val minSdkRaw = json["min_sdk"].int
            val minSdk = if (minSdkRaw > 0) minSdkRaw else 26
            val minSupportedRaw = json["min_supported_version_code"].int
            val minSupported = if (minSupportedRaw > 0) minSupportedRaw else 1
            val tag = json["tag"].string.trim().ifEmpty {
                if (versionName.startsWith("v", ignoreCase = true)) versionName else "v$versionName"
            }
            val fileName = json["file_name"].string.trim().ifEmpty {
                downloadPath.substringAfterLast('/')
            }

            return AppUpdateRelease(
                versionCode = versionCode,
                versionName = versionName,
                tag = tag,
                publishedAt = json["published_at"].string.trim(),
                notes = json["notes"].string.trim(),
                requirement = json["requirement"].string.trim().ifEmpty { "Android 8.0 及以上" },
                minSdk = minSdk,
                downloadPath = downloadPath,
                fileName = fileName,
                sizeLabel = json["size_label"].string.trim(),
                sizeBytes = sizeBytes,
                sha256 = sha256,
                minSupportedVersionCode = minSupported,
                forceUpdate = json["force_update"].flag,
            )
        }

        fun isSafeDownloadPath(path: String): Boolean {
            if (!path.startsWith("/downloads/")) return false
            if (path.startsWith("//") || path.contains("..") || path.contains('\\') || path.contains('\u0000')) {
                return false
            }
            if (path.contains('?') || path.contains('#')) return false
            val fileName = path.removePrefix("/downloads/")
            if (fileName.isEmpty() || fileName.contains('/')) return false
            return fileName.endsWith(".apk", ignoreCase = true)
        }
    }
}

object AppUpdatePolicy {
    const val RELEASE_PACKAGE_NAME = "cn.szzxai.sytime.android"
    private val cachedApkRegex = Regex("^sytime-android-(\\d+)\\.apk$")

    fun compareVersionNames(left: String, right: String): Int {
        val leftParts = parseVersionSegments(left)
        val rightParts = parseVersionSegments(right)
        val maxLen = maxOf(leftParts.size, rightParts.size)
        for (i in 0 until maxLen) {
            val l = leftParts.getOrElse(i) { 0 }
            val r = rightParts.getOrElse(i) { 0 }
            if (l != r) return l.compareTo(r)
        }
        return 0
    }

    private fun parseVersionSegments(raw: String): List<Int> {
        val cleaned = raw.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        if (cleaned.isEmpty()) return emptyList()
        return cleaned.split('.').map { part -> part.toIntOrNull() ?: 0 }
    }

    fun isNewer(
        release: AppUpdateRelease,
        currentVersionCode: Int,
        currentVersionName: String,
    ): Boolean {
        if (release.versionCode > currentVersionCode) return true
        if (release.versionCode == currentVersionCode) {
            return compareVersionNames(release.versionName, currentVersionName) > 0
        }
        return false
    }

    fun isMandatory(release: AppUpdateRelease, currentVersionCode: Int): Boolean {
        return release.forceUpdate || currentVersionCode < release.minSupportedVersionCode
    }

    fun isCompatible(release: AppUpdateRelease, deviceSdkInt: Int): Boolean {
        return deviceSdkInt >= release.minSdk
    }

    fun shouldAutoPrompt(
        release: AppUpdateRelease,
        currentVersionCode: Int,
        currentVersionName: String,
        deviceSdkInt: Int,
        ignoredVersionCode: Int,
    ): Boolean {
        if (!isNewer(release, currentVersionCode, currentVersionName)) return false
        if (!isCompatible(release, deviceSdkInt)) return false
        if (isMandatory(release, currentVersionCode)) return true
        return ignoredVersionCode != release.versionCode
    }

    fun apkCacheFileName(release: AppUpdateRelease): String {
        return "sytime-android-${release.versionCode}.apk"
    }

    fun parseCachedVersionCode(fileName: String): Int? {
        val match = cachedApkRegex.matchEntire(fileName) ?: return null
        return match.groupValues[1].toIntOrNull()
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun computeSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(16 * 1024)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun isValidApkMagic(file: File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        val header = ByteArray(4)
        val read = runCatching {
            FileInputStream(file).use { it.read(header) }
        }.getOrDefault(0)
        return read == 4 &&
            header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }
}

sealed interface AppUpdateStatus {
    data object Idle : AppUpdateStatus

    data class Checking(val manual: Boolean) : AppUpdateStatus

    data class UpToDate(val checkedAtMs: Long) : AppUpdateStatus

    data class Available(
        val release: AppUpdateRelease,
        val mandatory: Boolean,
    ) : AppUpdateStatus

    data class Downloading(
        val release: AppUpdateRelease,
        val mandatory: Boolean,
        val bytesRead: Long,
        val totalBytes: Long,
    ) : AppUpdateStatus {
        val progress: Float?
            get() = if (totalBytes > 0L) (bytesRead.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else null
    }

    data class Verifying(
        val release: AppUpdateRelease,
        val mandatory: Boolean,
    ) : AppUpdateStatus

    data class ReadyToInstall(
        val release: AppUpdateRelease,
        val mandatory: Boolean,
        val apkFile: File,
    ) : AppUpdateStatus

    data class NeedsInstallPermission(
        val release: AppUpdateRelease,
        val mandatory: Boolean,
        val apkFile: File,
    ) : AppUpdateStatus

    data class Failed(
        val release: AppUpdateRelease?,
        val mandatory: Boolean,
        val message: String,
    ) : AppUpdateStatus
}

class AppUpdateManager(
    private val appContext: Context,
    private val prefs: SharedPreferences,
    private val scope: CoroutineScope,
    private val apiProvider: () -> SytimeApiClient,
    private val postNotice: (String) -> Unit,
    private val isOfflineProvider: () -> Boolean,
    val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    val currentVersionName: String = BuildConfig.VERSION_NAME,
    val deviceSdkInt: Int = Build.VERSION.SDK_INT,
) {
    var status by mutableStateOf<AppUpdateStatus>(AppUpdateStatus.Idle)
        private set

    var showDialog by mutableStateOf(false)
        private set

    var autoCheckEnabled by mutableStateOf(prefs.getBoolean(PREF_AUTO_CHECK, true))
        private set

    var ignoredVersionCode by mutableIntStateOf(prefs.getInt(PREF_IGNORED_VERSION, 0))
        private set

    var latestRelease by mutableStateOf<AppUpdateRelease?>(null)
        private set

    private var hasAutoCheckedForOrigin = false
    private var pendingAutoCheckWhenOnline = false
    private var checkJob: Job? = null
    private var downloadJob: Job? = null

    private val _backgroundReadyEvents = MutableSharedFlow<AppUpdateRelease>(extraBufferCapacity = 2)
    val backgroundReadyEvents: SharedFlow<AppUpdateRelease> = _backgroundReadyEvents.asSharedFlow()

    private val _autoInstallTrigger = MutableSharedFlow<File>(extraBufferCapacity = 2)
    val autoInstallTrigger: SharedFlow<File> = _autoInstallTrigger.asSharedFlow()

    val hasAvailableUpdate: Boolean
        get() = latestRelease != null

    val isChecking: Boolean
        get() = status is AppUpdateStatus.Checking

    val isDownloadInProgress: Boolean
        get() = status is AppUpdateStatus.Downloading || status is AppUpdateStatus.Verifying

    val cleanCurrentVersionName: String
        get() = currentVersionName.substringBefore('-')

    private val updatesDir: File
        get() = File(appContext.cacheDir, "updates")

    init {
        scope.launch(Dispatchers.IO) {
            cleanupStaleApks()
        }
    }

    fun setAutoCheck(enabled: Boolean) {
        autoCheckEnabled = enabled
        prefs.edit().putBoolean(PREF_AUTO_CHECK, enabled).apply()
    }

    fun openDialogIfActive() {
        when (val current = status) {
            is AppUpdateStatus.Available,
            is AppUpdateStatus.Downloading,
            is AppUpdateStatus.Verifying,
            is AppUpdateStatus.ReadyToInstall,
            is AppUpdateStatus.NeedsInstallPermission,
            is AppUpdateStatus.Failed,
            -> {
                showDialog = true
            }
            else -> {
                val known = latestRelease
                if (known != null) {
                    val mandatory = AppUpdatePolicy.isMandatory(known, currentVersionCode)
                    status = AppUpdateStatus.Available(known, mandatory)
                    showDialog = true
                }
            }
        }
    }

    fun checkOnLaunchIfEnabled() {
        if (!autoCheckEnabled || hasAutoCheckedForOrigin) return
        if (isOfflineProvider()) {
            pendingAutoCheckWhenOnline = true
            return
        }
        hasAutoCheckedForOrigin = true
        pendingAutoCheckWhenOnline = false
        checkForUpdates(manual = false)
    }

    fun onNetworkAvailable() {
        if (pendingAutoCheckWhenOnline && autoCheckEnabled && !hasAutoCheckedForOrigin) {
            pendingAutoCheckWhenOnline = false
            hasAutoCheckedForOrigin = true
            checkForUpdates(manual = false)
        }
    }

    fun checkForUpdates(manual: Boolean) {
        when (val current = status) {
            is AppUpdateStatus.Downloading,
            is AppUpdateStatus.Verifying,
            -> {
                if (manual) showDialog = true
                return
            }
            is AppUpdateStatus.ReadyToInstall -> {
                if (current.apkFile.isFile) {
                    if (manual) showDialog = true
                    return
                }
            }
            is AppUpdateStatus.NeedsInstallPermission -> {
                if (current.apkFile.isFile) {
                    if (manual) showDialog = true
                    return
                }
            }
            is AppUpdateStatus.Checking -> {
                return
            }
            else -> Unit
        }

        if (isOfflineProvider()) {
            if (manual) {
                postNotice("网络已断开，暂时无法检查更新")
            } else {
                pendingAutoCheckWhenOnline = true
            }
            return
        }

        checkJob?.cancel()
        checkJob = scope.launch {
            status = AppUpdateStatus.Checking(manual = manual)
            try {
                val payload = apiProvider().request("/api/app/android/latest", authenticated = false)
                val release = AppUpdateRelease.fromJson(payload)
                    ?: throw ApiError(502, JsonValue.ofStrings(mapOf("error" to "服务器返回的版本信息无效")))

                if (!AppUpdatePolicy.isNewer(release, currentVersionCode, currentVersionName)) {
                    latestRelease = null
                    status = AppUpdateStatus.UpToDate(System.currentTimeMillis())
                    if (manual) {
                        postNotice("当前已是最新版本（v$cleanCurrentVersionName）")
                    }
                    return@launch
                }

                if (!AppUpdatePolicy.isCompatible(release, deviceSdkInt)) {
                    latestRelease = null
                    status = AppUpdateStatus.Idle
                    if (manual) {
                        postNotice("发现新版本 ${release.displayVersion}，需要 ${release.requirement}")
                    }
                    return@launch
                }

                latestRelease = release
                val mandatory = AppUpdatePolicy.isMandatory(release, currentVersionCode)
                val cachedApk = withContext(Dispatchers.IO) { findVerifiedCachedApk(release) }
                status = if (cachedApk != null) {
                    AppUpdateStatus.ReadyToInstall(release, mandatory, cachedApk)
                } else {
                    AppUpdateStatus.Available(release, mandatory)
                }

                val shouldPopup = manual || AppUpdatePolicy.shouldAutoPrompt(
                    release = release,
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    deviceSdkInt = deviceSdkInt,
                    ignoredVersionCode = ignoredVersionCode,
                )
                if (shouldPopup) {
                    showDialog = true
                }
            } catch (e: CancellationException) {
                if (status is AppUpdateStatus.Checking) {
                    status = AppUpdateStatus.Idle
                }
                throw e
            } catch (e: Exception) {
                status = AppUpdateStatus.Idle
                if (manual) {
                    postNotice("检查更新失败：${e.message ?: "请稍后重试"}")
                }
            }
        }
    }

    fun startDownload(release: AppUpdateRelease) {
        val mandatory = AppUpdatePolicy.isMandatory(release, currentVersionCode)
        downloadJob?.cancel()
        downloadJob = scope.launch {
            val existing = withContext(Dispatchers.IO) { findVerifiedCachedApk(release) }
            if (existing != null) {
                status = AppUpdateStatus.ReadyToInstall(release, mandatory, existing)
                if (showDialog) {
                    _autoInstallTrigger.tryEmit(existing)
                } else {
                    _backgroundReadyEvents.tryEmit(release)
                }
                return@launch
            }

            val destination = File(updatesDir, AppUpdatePolicy.apkCacheFileName(release))
            status = AppUpdateStatus.Downloading(
                release = release,
                mandatory = mandatory,
                bytesRead = 0L,
                totalBytes = release.sizeBytes ?: -1L,
            )

            try {
                withContext(Dispatchers.IO) { cleanupOtherCachedApks(destination.name) }
                val downloaded = apiProvider().downloadFile(
                    path = release.downloadPath,
                    destination = destination,
                    expectedSha256 = release.sha256,
                    onProgress = { bytesRead, totalBytes ->
                        val effectiveTotal = when {
                            totalBytes > 0L -> totalBytes
                            release.sizeBytes != null && release.sizeBytes > 0L -> release.sizeBytes
                            else -> -1L
                        }
                        scope.launch {
                            if (status is AppUpdateStatus.Downloading) {
                                status = AppUpdateStatus.Downloading(
                                    release = release,
                                    mandatory = mandatory,
                                    bytesRead = bytesRead,
                                    totalBytes = effectiveTotal,
                                )
                            }
                        }
                    },
                )

                status = AppUpdateStatus.Verifying(release = release, mandatory = mandatory)
                val verifyError = withContext(Dispatchers.IO) { verifyDownloadedApk(downloaded.file, release) }
                if (verifyError != null) {
                    withContext(Dispatchers.IO) { downloaded.file.delete() }
                    status = AppUpdateStatus.Failed(release = release, mandatory = mandatory, message = verifyError)
                    if (!showDialog) {
                        if (mandatory) showDialog = true else postNotice("更新校验失败：$verifyError")
                    }
                    return@launch
                }

                status = AppUpdateStatus.ReadyToInstall(
                    release = release,
                    mandatory = mandatory,
                    apkFile = downloaded.file,
                )
                if (showDialog) {
                    _autoInstallTrigger.tryEmit(downloaded.file)
                } else {
                    _backgroundReadyEvents.tryEmit(release)
                }
            } catch (e: CancellationException) {
                status = AppUpdateStatus.Available(release = release, mandatory = mandatory)
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "安装包下载失败，请稍后重试"
                status = AppUpdateStatus.Failed(release = release, mandatory = mandatory, message = msg)
                if (!showDialog) {
                    if (mandatory) showDialog = true else postNotice("更新下载失败：$msg")
                }
            }
        }
    }

    fun cancelDownload() {
        val current = status
        downloadJob?.cancel()
        downloadJob = null
        val release = when (current) {
            is AppUpdateStatus.Downloading -> current.release
            is AppUpdateStatus.Verifying -> current.release
            else -> latestRelease
        }
        if (release != null) {
            val mandatory = AppUpdatePolicy.isMandatory(release, currentVersionCode)
            status = AppUpdateStatus.Available(release = release, mandatory = mandatory)
            if (!mandatory) {
                showDialog = false
            }
        } else {
            status = AppUpdateStatus.Idle
            showDialog = false
        }
        postNotice("已取消下载更新")
    }

    fun sendToBackground() {
        val current = status
        if (current is AppUpdateStatus.Downloading && !current.mandatory) {
            showDialog = false
            postNotice("正在后台下载 ${current.release.displayVersion}，完成后将提醒安装")
        }
    }

    fun dismissLater() {
        val mandatory = when (val current = status) {
            is AppUpdateStatus.Available -> current.mandatory
            is AppUpdateStatus.Downloading -> current.mandatory
            is AppUpdateStatus.Verifying -> current.mandatory
            is AppUpdateStatus.ReadyToInstall -> current.mandatory
            is AppUpdateStatus.NeedsInstallPermission -> current.mandatory
            is AppUpdateStatus.Failed -> current.mandatory
            else -> false
        }
        if (!mandatory) {
            showDialog = false
        }
    }

    fun ignoreRelease(release: AppUpdateRelease) {
        if (AppUpdatePolicy.isMandatory(release, currentVersionCode)) return
        ignoredVersionCode = release.versionCode
        prefs.edit().putInt(PREF_IGNORED_VERSION, release.versionCode).apply()
        showDialog = false
        postNotice("已忽略 ${release.displayVersion}，可随时在设置中手动检查更新")
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
    }

    fun buildUnknownSourcesIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        )
    }

    fun launchInstall(context: Context, apkFile: File): Boolean {
        val release = latestRelease
        val mandatory = release?.let { AppUpdatePolicy.isMandatory(it, currentVersionCode) } ?: false
        if (!apkFile.isFile) {
            if (release != null) {
                status = AppUpdateStatus.Failed(release, mandatory, "安装包文件已失效，请重新下载")
            }
            return false
        }
        if (!canRequestPackageInstalls(context)) {
            if (release != null) {
                status = AppUpdateStatus.NeedsInstallPermission(release, mandatory, apkFile)
            }
            showDialog = true
            return false
        }
        val uri = runCatching {
            FileProvider.getUriForFile(
                context,
                "${BuildConfig.APPLICATION_ID}.fileprovider",
                apkFile,
            )
        }.getOrElse {
            if (release != null) {
                status = AppUpdateStatus.Failed(release, mandatory, "无法读取安装包文件，请重试")
            }
            return false
        }

        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, APK_MIME_TYPE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            context.startActivity(installIntent)
            if (release != null) {
                status = AppUpdateStatus.ReadyToInstall(release, mandatory, apkFile)
            }
            true
        }.getOrElse {
            if (release != null) {
                status = AppUpdateStatus.Failed(release, mandatory, "无法调起系统安装器，请尝试在浏览器下载安装")
            }
            false
        }
    }

    fun onInstallPermissionReturned(context: Context) {
        val current = status
        if (current is AppUpdateStatus.NeedsInstallPermission) {
            if (canRequestPackageInstalls(context)) {
                launchInstall(context, current.apkFile)
            }
        }
    }

    fun resetForOriginChange() {
        checkJob?.cancel()
        downloadJob?.cancel()
        checkJob = null
        downloadJob = null
        hasAutoCheckedForOrigin = false
        pendingAutoCheckWhenOnline = false
        latestRelease = null
        showDialog = false
        status = AppUpdateStatus.Idle
    }

    private fun findVerifiedCachedApk(release: AppUpdateRelease): File? {
        val file = File(updatesDir, AppUpdatePolicy.apkCacheFileName(release))
        if (!file.isFile) return null
        if (release.sizeBytes != null && release.sizeBytes > 0L && file.length() != release.sizeBytes) {
            file.delete()
            return null
        }
        val expectedSha = release.sha256?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (expectedSha.isNotEmpty()) {
            val actualSha = runCatching { AppUpdatePolicy.computeSha256(file) }.getOrNull()
            if (actualSha != expectedSha) {
                file.delete()
                return null
            }
        }
        if (verifyDownloadedApk(file, release) != null) {
            file.delete()
            return null
        }
        return file
    }

    private fun verifyDownloadedApk(file: File, release: AppUpdateRelease): String? {
        if (!AppUpdatePolicy.isValidApkMagic(file)) {
            return "安装包格式无效，请重试"
        }
        val info = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageArchiveInfo(
                    file.absolutePath,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            }
        }.getOrNull() ?: return "安装包解析失败，文件可能已损坏，请重试"

        val validPackages = setOf(AppUpdatePolicy.RELEASE_PACKAGE_NAME, BuildConfig.APPLICATION_ID)
        if (info.packageName !in validPackages) {
            return "安装包包名不匹配，已取消安装"
        }
        val archiveVersionCode = PackageInfoCompat.getLongVersionCode(info)
        if (archiveVersionCode < release.versionCode.toLong()) {
            return "安装包版本与更新信息不符，请重试"
        }
        return null
    }

    private fun cleanupStaleApks() {
        val dir = updatesDir
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.name.endsWith(".part")) {
                file.delete()
                return@forEach
            }
            val code = AppUpdatePolicy.parseCachedVersionCode(file.name)
            if (code == null || code <= currentVersionCode) {
                file.delete()
            }
        }
    }

    private fun cleanupOtherCachedApks(keepFileName: String) {
        val dir = updatesDir
        if (!dir.isDirectory) return
        dir.listFiles()?.forEach { file ->
            if (file.name != keepFileName && !file.name.endsWith(".part")) {
                file.delete()
            }
        }
    }

    companion object {
        private const val PREF_AUTO_CHECK = "auto_check_updates"
        private const val PREF_IGNORED_VERSION = "ignored_update_version_code"
        private const val APK_MIME_TYPE = "application/vnd.android.package-archive"
    }
}
