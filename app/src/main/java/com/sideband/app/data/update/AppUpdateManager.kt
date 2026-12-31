package com.sideband.app.data.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.sideband.app.BuildConfig
import com.sideband.app.data.settings.SettingsRepository
import com.sideband.app.domain.update.AppVersion
import com.sideband.app.domain.update.ReleaseAsset
import com.sideband.app.domain.update.UpdateInfo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

sealed class UpdateStatus {
    data object Idle : UpdateStatus()
    data object Checking : UpdateStatus()
    data class UpToDate(val message: String) : UpdateStatus()
    data class Available(val info: UpdateInfo) : UpdateStatus()
    data class Downloading(val info: UpdateInfo, val progressPercent: Int) : UpdateStatus()
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateStatus()
    data class Error(val message: String) : UpdateStatus()
}

data class UpdateUiState(
    val status: UpdateStatus = UpdateStatus.Idle,
    val bannerDismissed: Boolean = false,
)

/**
 * Checks GitHub Releases for newer versions of Sideband and downloads matching APKs
 * into `cacheDir/updates/` for handoff to Android's package installer via [FileProvider].
 *
 * Requires no API keys or external app stores.
 */
@Singleton
class AppUpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val settingsRepository: SettingsRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(UpdateUiState())
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val autoChecked = AtomicBoolean(false)
    private var downloadJob: Job? = null
    @Volatile
    private var activeCall: Call? = null

    fun checkForUpdates(manual: Boolean) {
        val current = _state.value.status
        if (current is UpdateStatus.Checking || current is UpdateStatus.Downloading) return

        scope.launch {
            if (!manual) {
                val autoEnabled = runCatching {
                    settingsRepository.settings.first().autoCheckUpdates
                }.getOrDefault(true)
                if (!autoEnabled) return@launch
                if (!autoChecked.compareAndSet(false, true)) return@launch
            }

            if (manual) {
                _state.value = UpdateUiState(status = UpdateStatus.Checking)
            }

            try {
                val json = fetchLatestReleaseJson()
                if (json == null) {
                    if (manual) {
                        _state.value = UpdateUiState(
                            status = UpdateStatus.Error("No published releases found yet."),
                        )
                    }
                    return@launch
                }

                val tagName = json.optString("tag_name").trim()
                val releaseTitle = json.optString("name").trim().ifEmpty { tagName }
                val releaseNotes = json.optString("body").trim()
                val htmlUrl = json.optString("html_url").trim().ifEmpty { BuildConfig.GITHUB_RELEASES_URL }

                if (tagName.isEmpty() || !AppVersion.isNewer(tagName, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) {
                    if (manual) {
                        _state.value = UpdateUiState(
                            status = UpdateStatus.UpToDate("Sideband is up to date (v${BuildConfig.VERSION_NAME})."),
                        )
                    }
                    return@launch
                }

                val assetsJson = json.optJSONArray("assets")
                val assets = buildList {
                    if (assetsJson != null) {
                        for (i in 0 until assetsJson.length()) {
                            val obj = assetsJson.optJSONObject(i) ?: continue
                            val name = obj.optString("name")
                            val dl = obj.optString("browser_download_url")
                            val size = obj.optLong("size", 0L)
                            if (name.isNotBlank() && dl.isNotBlank()) {
                                add(ReleaseAsset(name = name, downloadUrl = dl, sizeBytes = size))
                            }
                        }
                    }
                }

                val chosen = AppVersion.selectBestApkAsset(assets, Build.SUPPORTED_ABIS.toList())
                if (chosen == null) {
                    if (manual) {
                        _state.value = UpdateUiState(
                            status = UpdateStatus.Error("A newer version is available, but no compatible APK is attached yet."),
                        )
                    }
                    return@launch
                }

                _state.value = UpdateUiState(
                    status = UpdateStatus.Available(
                        UpdateInfo(
                            tagName = tagName,
                            title = releaseTitle,
                            releaseNotes = releaseNotes,
                            htmlUrl = htmlUrl,
                            asset = chosen,
                        ),
                    ),
                    bannerDismissed = false,
                )
            } catch (he: HttpBusyException) {
                if (manual) {
                    _state.value = UpdateUiState(
                        status = UpdateStatus.Error(he.message ?: "Update service is temporarily busy. Please try again in a few minutes."),
                    )
                }
            } catch (he: HttpGenericException) {
                if (manual) {
                    _state.value = UpdateUiState(
                        status = UpdateStatus.Error(he.message ?: "Couldn't check for updates right now. Please try again."),
                    )
                }
            } catch (_: UnknownHostException) {
                if (manual) {
                    _state.value = UpdateUiState(
                        status = UpdateStatus.Error("You're offline. Connect to the internet to check for updates."),
                    )
                }
            } catch (_: IOException) {
                if (manual) {
                    _state.value = UpdateUiState(
                        status = UpdateStatus.Error("You're offline. Connect to the internet to check for updates."),
                    )
                }
            } catch (_: Exception) {
                if (manual) {
                    _state.value = UpdateUiState(
                        status = UpdateStatus.Error("Couldn't check for updates right now. Please try again."),
                    )
                }
            }
        }
    }

    private class HttpBusyException(message: String) : IOException(message)
    private class HttpGenericException(message: String) : IOException(message)

    /**
     * Fetches the latest stable GitHub Release; if `/releases/latest` returns 404 (which
     * GitHub does when only pre-releases exist), falls back to `/releases?per_page=5` and
     * returns the first non-draft release.
     */
    private fun fetchLatestReleaseJson(): JSONObject? {
        val latestUrl = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases/latest"
        val latestReq = Request.Builder()
            .url(latestUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Sideband/${BuildConfig.VERSION_NAME}")
            .build()

        okHttpClient.newCall(latestReq).execute().use { resp ->
            when {
                resp.isSuccessful -> return JSONObject(resp.body?.string().orEmpty())
                resp.code == 403 || resp.code == 429 -> {
                    throw HttpBusyException("Update service is temporarily busy. Please try again in a few minutes.")
                }
                resp.code != 404 -> {
                    throw HttpGenericException("Couldn't check for updates right now. Please try again.")
                }
            }
        }

        val listUrl = "https://api.github.com/repos/${BuildConfig.GITHUB_REPO}/releases?per_page=5"
        val listReq = Request.Builder()
            .url(listUrl)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Sideband/${BuildConfig.VERSION_NAME}")
            .build()

        okHttpClient.newCall(listReq).execute().use { resp ->
            when {
                resp.code == 404 -> return null
                resp.code == 403 || resp.code == 429 -> {
                    throw HttpBusyException("Update service is temporarily busy. Please try again in a few minutes.")
                }
                !resp.isSuccessful -> {
                    throw HttpGenericException("Couldn't check for updates right now. Please try again.")
                }
            }
            val arr = JSONArray(resp.body?.string().orEmpty())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (!obj.optBoolean("draft", false)) {
                    return obj
                }
            }
            return null
        }
    }

    fun downloadUpdate(info: UpdateInfo) {
        downloadJob?.cancel()
        activeCall?.cancel()

        downloadJob = scope.launch {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Remove any stale APK/part files before starting
            updatesDir.listFiles()?.forEach { it.delete() }

            val partFile = File(updatesDir, "${info.asset.name}.part")
            val apkFile = File(updatesDir, info.asset.name)
            _state.value = UpdateUiState(status = UpdateStatus.Downloading(info, 0), bannerDismissed = false)

            try {
                val req = Request.Builder()
                    .url(info.asset.downloadUrl)
                    .header("User-Agent", "Sideband/${BuildConfig.VERSION_NAME}")
                    .build()
                val call = okHttpClient.newCall(req)
                activeCall = call

                call.execute().use { resp ->
                    if (!resp.isSuccessful) {
                        _state.value = UpdateUiState(
                            status = UpdateStatus.Error("Couldn't download the update. Please try again."),
                        )
                        return@launch
                    }
                    val body = resp.body ?: throw IOException("Empty download response")
                    val total = body.contentLength().takeIf { it > 0L } ?: info.asset.sizeBytes
                    var downloaded = 0L
                    var lastPct = 0
                    val buffer = ByteArray(64 * 1024)

                    FileOutputStream(partFile).use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                val n = input.read(buffer)
                                if (n == -1) break
                                out.write(buffer, 0, n)
                                downloaded += n
                                if (total > 0L) {
                                    val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        _state.update {
                                            it.copy(status = UpdateStatus.Downloading(info, pct))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                if (apkFile.exists()) apkFile.delete()
                val renamed = partFile.renameTo(apkFile)
                if (!renamed || !apkFile.exists() || apkFile.length() == 0L) {
                    throw IOException("Failed to finalize downloaded update file")
                }

                _state.value = UpdateUiState(
                    status = UpdateStatus.ReadyToInstall(info, apkFile),
                    bannerDismissed = false,
                )
            } catch (_: CancellationException) {
                partFile.delete()
                _state.value = UpdateUiState(status = UpdateStatus.Available(info), bannerDismissed = false)
            } catch (_: IOException) {
                partFile.delete()
                _state.value = UpdateUiState(
                    status = UpdateStatus.Error("Download interrupted. Check your connection and try again."),
                )
            } catch (_: Exception) {
                partFile.delete()
                _state.value = UpdateUiState(
                    status = UpdateStatus.Error("Download failed. Please try again."),
                )
            } finally {
                activeCall = null
            }
        }
    }

    fun cancelDownload() {
        val current = _state.value.status
        activeCall?.cancel()
        downloadJob?.cancel()
        downloadJob = null
        if (current is UpdateStatus.Downloading) {
            _state.value = UpdateUiState(status = UpdateStatus.Available(current.info), bannerDismissed = false)
        }
    }

    fun dismissBanner() {
        _state.update { it.copy(bannerDismissed = true) }
    }

    fun clearTransientError() {
        val s = _state.value.status
        if (s is UpdateStatus.Error || s is UpdateStatus.UpToDate) {
            _state.value = UpdateUiState(status = UpdateStatus.Idle)
        }
    }

    fun canRequestPackageInstalls(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun createUnknownSourcesIntent(): Intent = Intent(
        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
        Uri.parse("package:${context.packageName}"),
    )

    fun createInstallIntent(apkFile: File): Intent {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile,
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
