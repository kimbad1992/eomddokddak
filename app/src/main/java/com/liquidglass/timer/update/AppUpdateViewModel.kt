package com.liquidglass.timer.update

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.liquidglass.timer.BuildConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

enum class UpdatePhase {
    IDLE,
    CHECKING,
    UP_TO_DATE,
    UPDATE_AVAILABLE,
    DOWNLOADING,
    READY_TO_INSTALL,
    ERROR
}

data class UpdateUiState(
    val currentVersion: String = BuildConfig.VERSION_NAME,
    val autoCheckEnabled: Boolean = true,
    val phase: UpdatePhase = UpdatePhase.IDLE,
    val availableRelease: GitHubReleaseInfo? = null,
    val downloadProgress: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadedApkPath: String? = null,
    val message: String? = null,
    val showAutoPromptDialog: Boolean = false,
    val releaseHistory: List<GitHubReleaseInfo> = emptyList(),
    val isLoadingHistory: Boolean = false,
    val historyError: String? = null
)

class AppUpdateViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var activeJob: Job? = null
    private var historyJob: Job? = null

    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersion = BuildConfig.VERSION_NAME,
            autoCheckEnabled = prefs.getBoolean(KEY_AUTO_CHECK, true)
        )
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    init {
        if (_uiState.value.autoCheckEnabled) {
            val lastCheck = prefs.getLong(KEY_LAST_CHECK_MS, 0L)
            if (System.currentTimeMillis() - lastCheck >= AUTO_CHECK_INTERVAL_MS) {
                checkForUpdate(manual = false)
            }
        }
    }

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
        _uiState.update { it.copy(autoCheckEnabled = enabled) }
    }

    fun dismissAutoPrompt() {
        _uiState.update { it.copy(showAutoPromptDialog = false) }
    }

    fun checkForUpdate(manual: Boolean = true) {
        if (_uiState.value.phase == UpdatePhase.CHECKING || _uiState.value.phase == UpdatePhase.DOWNLOADING) {
            return
        }

        activeJob?.cancel()
        _uiState.update {
            it.copy(
                phase = UpdatePhase.CHECKING,
                message = "GitHub 릴리즈 확인 중..."
            )
        }

        activeJob = viewModelScope.launch {
            val result = AppUpdateManager.checkLatestRelease(BuildConfig.VERSION_NAME)
            prefs.edit().putLong(KEY_LAST_CHECK_MS, System.currentTimeMillis()).apply()

            when (result) {
                is UpdateCheckResult.UpdateAvailable -> {
                    _uiState.update {
                        it.copy(
                            phase = UpdatePhase.UPDATE_AVAILABLE,
                            availableRelease = result.release,
                            message = "새 버전 ${result.release.tagName} 사용 가능",
                            showAutoPromptDialog = !manual
                        )
                    }
                }
                is UpdateCheckResult.UpToDate -> {
                    val msg = if (result.latestTag == null) {
                        "최신 버전입니다 (v${result.currentVersion} · 아직 배포된 릴리즈 없음)"
                    } else {
                        "최신 버전입니다 (v${result.currentVersion})"
                    }
                    _uiState.update {
                        it.copy(
                            phase = UpdatePhase.UP_TO_DATE,
                            availableRelease = null,
                            message = msg,
                            showAutoPromptDialog = false
                        )
                    }
                }
                is UpdateCheckResult.Error -> {
                    _uiState.update {
                        it.copy(
                            phase = if (manual) UpdatePhase.ERROR else UpdatePhase.IDLE,
                            message = if (manual) result.message else null,
                            showAutoPromptDialog = false
                        )
                    }
                }
            }
        }
    }

    fun loadReleaseHistory(forceRefresh: Boolean = false) {
        val current = _uiState.value
        if (current.isLoadingHistory) return
        if (!forceRefresh && current.releaseHistory.isNotEmpty()) return

        historyJob?.cancel()
        _uiState.update { it.copy(isLoadingHistory = true, historyError = null) }

        historyJob = viewModelScope.launch {
            when (val result = AppUpdateManager.fetchReleaseHistory(perPage = 20)) {
                is ReleaseHistoryResult.Success -> {
                    _uiState.update {
                        it.copy(
                            releaseHistory = result.releases,
                            isLoadingHistory = false,
                            historyError = null
                        )
                    }
                }
                is ReleaseHistoryResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isLoadingHistory = false,
                            historyError = result.message
                        )
                    }
                }
            }
        }
    }

    fun startDownloadAndInstall(targetRelease: GitHubReleaseInfo? = null) {
        val release = targetRelease ?: _uiState.value.availableRelease ?: return
        if (_uiState.value.phase == UpdatePhase.DOWNLOADING) return

        activeJob?.cancel()
        _uiState.update {
            it.copy(
                availableRelease = release,
                phase = UpdatePhase.DOWNLOADING,
                downloadProgress = 0f,
                downloadedBytes = 0L,
                totalBytes = release.apkSizeBytes,
                message = "${release.tagName} APK 다운로드 중..."
            )
        }

        activeJob = viewModelScope.launch {
            val result = AppUpdateManager.downloadApk(
                context = appContext,
                release = release,
                onProgress = { downloaded, total ->
                    val frac = if (total > 0L) (downloaded.toFloat() / total).coerceIn(0f, 1f) else 0f
                    _uiState.update {
                        it.copy(
                            downloadProgress = frac,
                            downloadedBytes = downloaded,
                            totalBytes = total
                        )
                    }
                }
            )

            result.fold(
                onSuccess = { apkFile ->
                    _uiState.update {
                        it.copy(
                            phase = UpdatePhase.READY_TO_INSTALL,
                            downloadProgress = 1f,
                            downloadedApkPath = apkFile.absolutePath,
                            message = "다운로드 완료! 설치 화면을 엽니다."
                        )
                    }
                    triggerInstallDownloadedApk()
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            phase = UpdatePhase.ERROR,
                            message = err.localizedMessage ?: "APK 다운로드에 실패했습니다."
                        )
                    }
                }
            )
        }
    }

    fun triggerInstallDownloadedApk() {
        val path = _uiState.value.downloadedApkPath ?: return
        val file = File(path)
        when (AppUpdateManager.launchApkInstaller(appContext, file)) {
            InstallLaunchResult.LAUNCHED -> {
                _uiState.update { it.copy(message = "시스템 설치 화면을 실행했습니다.") }
            }
            InstallLaunchResult.NEEDS_INSTALL_PERMISSION -> {
                _uiState.update {
                    it.copy(message = "'알 수 없는 앱 설치' 권한 허용 후 [설치하기]를 다시 눌러 주세요.")
                }
            }
            InstallLaunchResult.FAILED -> {
                _uiState.update {
                    it.copy(
                        phase = UpdatePhase.ERROR,
                        message = "APK 설치를 시작할 수 없습니다. 다시 다운로드해 주세요."
                    )
                }
            }
        }
    }

    companion object {
        private const val PREFS_NAME = "eomddokddak_update_prefs"
        private const val KEY_AUTO_CHECK = "auto_check_updates"
        private const val KEY_LAST_CHECK_MS = "last_check_ms"
        private const val AUTO_CHECK_INTERVAL_MS = 3 * 60 * 60_000L // 3 hours
    }
}
