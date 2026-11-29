package com.nettwork.policethief.presentation.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nettwork.policethief.config.AppConfig
import com.nettwork.policethief.domain.repository.DevSettingsRepository
import com.nettwork.policethief.domain.model.AppResult
import com.nettwork.policethief.domain.model.LocationFailureReason
import com.nettwork.policethief.domain.model.PlayerLocation
import com.nettwork.policethief.domain.model.RealtimeConnectionState
import com.nettwork.policethief.domain.model.ServerStatus
import com.nettwork.policethief.domain.model.User
import com.nettwork.policethief.domain.repository.AuthRepository
import com.nettwork.policethief.domain.repository.GameRepository
import com.nettwork.policethief.domain.repository.LocationRepository
import com.nettwork.policethief.domain.repository.RealtimeRepository
import com.nettwork.policethief.domain.usecase.CheckServerStatusUseCase
import com.nettwork.policethief.domain.usecase.locationReason
import com.nettwork.policethief.platform.AppPermission
import com.nettwork.policethief.platform.PermissionController
import com.nettwork.policethief.platform.PermissionState
import com.nettwork.policethief.shared.model.GameStatus
import com.nettwork.policethief.shared.model.PlayerRole
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** 앱 재실행 시 돌아갈 경기. started = false 면 준비(역할 공개) 화면, true 면 역할별 지도. */
data class ResumeTarget(val gameId: String, val started: Boolean, val role: PlayerRole)

/** 서버 연결 상태(REST). */
sealed interface ServerUiState {
    data object Checking : ServerUiState
    data class Online(val status: ServerStatus) : ServerUiState
    /** retrying = 다시 확인 중. 성공 응답 전까지는 계속 오프라인으로 취급해 매칭을 막는다. */
    data class Offline(val message: String, val retrying: Boolean = false) : ServerUiState
}

/** 현재 위치 카드 상태. 실패 시 마지막 위치를 함께 보여 준다(부분 상태). */
sealed interface LocationUiState {
    data object Idle : LocationUiState
    data object Loading : LocationUiState
    data class Available(val location: PlayerLocation) : LocationUiState
    data class Failed(val message: String, val reason: LocationFailureReason?, val lastKnown: PlayerLocation?) : LocationUiState
}

data class HomeUiState(
    val user: User? = null,
    val server: ServerUiState = ServerUiState.Checking,
    val location: LocationUiState = LocationUiState.Idle,
    val locationPermissionGranted: Boolean = true,
    val cameraPermissionGranted: Boolean = true,
    val isMockLocation: Boolean = false,
    val isMockGame: Boolean = false,
    val isDevBuild: Boolean = false,
) {
    /**
     * 서버가 닿지 않으면 매칭을 시작할 수 없다. 서버 없이 화면만 보는 Mock 경기는 예외.
     * 확인 중일 때는 막지 않는다(느린 응답 때문에 버튼이 깜빡이지 않도록).
     */
    val canStartMatching: Boolean get() = server !is ServerUiState.Offline || isMockGame
}

/**
 * 홈(S-04). "지금 매칭할 수 있는 상태인가"만 보여 준다:
 * 사용자 정보(GET /api/users/me 로 복구된 값), 서버 상태(GET /api/health), 현재 위치(GPS/테스트 좌표), 위치·카메라 권한.
 * 서버 주소·WebSocket·좌표·위치 전송 같은 개발 정보는 설정 화면(개발 빌드)에서 본다.
 */
class HomeViewModel(
    private val auth: AuthRepository,
    private val checkServer: CheckServerStatusUseCase,
    private val locations: LocationRepository,
    private val realtime: RealtimeRepository,
    devSettings: DevSettingsRepository,
    config: AppConfig,
    private val games: GameRepository,
    private val permissions: PermissionController,
) : ViewModel() {
    private val resumeChannel = Channel<ResumeTarget>(Channel.CONFLATED)

    /** 진행 중인 경기가 있을 때 한 번 내보낸다. */
    val resume: Flow<ResumeTarget> = resumeChannel.receiveAsFlow()
    private var resumeChecked = false
    private val local = MutableStateFlow(
        HomeUiState(
            isDevBuild = config.isDevBuild,
            isMockGame = devSettings.current.value.useMockGameData,
        ),
    )

    val uiState: StateFlow<HomeUiState> = combine(local, auth.currentUser, devSettings.current) { state, user, dev ->
        state.copy(user = user, isMockLocation = state.isDevBuild && dev.useMockLocation)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), local.value)

    init {
        refreshPermissions()
        refreshServer()
        refreshLocation()
        realtime.connect()
    }

    /** 설정 앱에서 권한을 바꾸고 돌아왔을 때도 최신 상태를 보이도록 화면이 다시 보일 때마다 부른다. */
    fun refreshPermissions() {
        local.update {
            it.copy(
                locationPermissionGranted = permissions.status(AppPermission.LOCATION) == PermissionState.GRANTED,
                cameraPermissionGranted = permissions.status(AppPermission.CAMERA) == PermissionState.GRANTED,
            )
        }
    }

    fun refreshServer() {
        local.update {
            val current = it.server
            it.copy(server = if (current is ServerUiState.Offline) current.copy(retrying = true) else ServerUiState.Checking)
        }
        viewModelScope.launch {
            val server = when (val result = checkServer()) {
                is AppResult.Success -> ServerUiState.Online(result.value)
                is AppResult.Failure -> ServerUiState.Offline(result.error.userMessage)
            }
            local.update { it.copy(server = server) }
            // 서버가 살아났는데 WebSocket 이 실패 상태라면 다시 연결을 시도한다.
            if (server is ServerUiState.Online && realtime.connectionState.value is RealtimeConnectionState.Failed) {
                realtime.disconnect()
                realtime.connect()
            }
            if (server is ServerUiState.Online) {
                auth.refreshMe()
                checkActiveGame()
            }
        }
    }

    private suspend fun checkActiveGame() {
        if (resumeChecked) return
        val game = (games.currentGame() as? AppResult.Success)?.value ?: return
        resumeChecked = true
        val me = game.players.firstOrNull { it.userId == auth.currentUser.value?.userId } ?: return
        resumeChannel.send(ResumeTarget(game.gameId, started = game.status == GameStatus.PLAYING, role = me.role))
    }

    fun refreshLocation() {
        local.update { it.copy(location = LocationUiState.Loading) }
        viewModelScope.launch {
            val next = when (val result = locations.fetchCurrentLocation()) {
                is AppResult.Success -> LocationUiState.Available(result.value)
                is AppResult.Failure -> LocationUiState.Failed(result.error.userMessage, result.error.locationReason(), locations.lastLocation.value)
            }
            local.update { it.copy(location = next) }
        }
    }
}
