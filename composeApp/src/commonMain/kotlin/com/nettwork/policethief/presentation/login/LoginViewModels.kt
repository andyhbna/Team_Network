package com.nettwork.policethief.presentation.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nettwork.policethief.config.AppConfig
import com.nettwork.policethief.domain.model.AppError
import com.nettwork.policethief.domain.repository.ServerAddressProvider
import com.nettwork.policethief.domain.model.AppResult
import com.nettwork.policethief.domain.repository.SessionRestoreResult
import com.nettwork.policethief.domain.usecase.GuestLoginUseCase
import com.nettwork.policethief.domain.usecase.RestoreSessionUseCase
import com.nettwork.policethief.platform.AppPermission
import com.nettwork.policethief.platform.PermissionController
import com.nettwork.policethief.platform.PermissionState
import com.nettwork.policethief.shared.rules.NicknamePolicy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---------------- 앱 시작(세션 복구) ----------------

sealed interface LaunchUiState {
    data object Restoring : LaunchUiState
    /**
     * 원인([message]) → 할 일([hint]) 순서로 보여 주기 위해 나눠 둔다.
     * [serverUrl] 은 개발 빌드에서만 채워진다(설정에서 바꿀 수 있게 현재 주소를 알린다).
     */
    data class Failed(val message: String, val hint: String? = null, val serverUrl: String? = null) : LaunchUiState
}

sealed interface LaunchEvent {
    data object GoHome : LaunchEvent
    data object GoLogin : LaunchEvent
}

/** 저장된 토큰으로 로그인 상태를 복구한다. 네트워크 오류 시 저장된 프로필로 오프라인 진입한다. */
class LaunchViewModel(
    private val restoreSession: RestoreSessionUseCase,
    private val urls: ServerAddressProvider,
    private val config: AppConfig,
) : ViewModel() {
    /** 개발 빌드에서만 "서버 주소 바꾸기"를 보여 준다. */
    val isDevBuild: Boolean get() = config.isDevBuild

    private val state = MutableStateFlow<LaunchUiState>(LaunchUiState.Restoring)
    val uiState: StateFlow<LaunchUiState> = state.asStateFlow()

    // 일회성 채널 대신 상태로 보관한다: 화면이 멈춰 있는 동안(설정 화면 위 등) 도착한 이동도 확인(ack) 전까지 사라지지 않는다.
    private val pending = MutableStateFlow<LaunchEvent?>(null)
    val pendingNavigation: StateFlow<LaunchEvent?> = pending.asStateFlow()

    fun onNavigationHandled() {
        pending.value = null
    }

    init {
        restore()
    }

    fun restore() {
        state.value = LaunchUiState.Restoring
        // 다시 시도하면 이전에 처리되지 않은 이동(예: "새로 로그인")은 무효다.
        pending.value = null
        viewModelScope.launch {
            when (val result = restoreSession()) {
                is AppResult.Success -> pending.value =
                    if (result.value is SessionRestoreResult.Restored) LaunchEvent.GoHome else LaunchEvent.GoLogin
                is AppResult.Failure -> state.value = failure(result.error)
            }
        }
    }

    /** 서버에 닿지 못한 경우 그 사실과 할 일을 분명히 알리고, 개발 빌드에서는 현재 서버 주소도 보여 준다. */
    private fun failure(error: AppError): LaunchUiState.Failed {
        if (error !is AppError.Network) return LaunchUiState.Failed(error.userMessage)
        return LaunchUiState.Failed(
            message = "서버에 연결하지 못했습니다",
            hint = "네트워크 상태를 확인하거나, 설정에서 서버 주소를 확인하세요.",
            serverUrl = if (config.isDevBuild) urls.baseUrl() else null,
        )
    }
}

// ---------------- 게스트 로그인 (S-01) ----------------

data class LoginUiState(
    val nickname: String = "",
    val isSubmitting: Boolean = false,
    /** 닉네임 입력칸 아래 표시할 문구. */
    val fieldError: String? = null,
    /** 서버·네트워크 오류. 입력값은 유지된다. */
    val submitError: String? = null,
) {
    val canSubmit: Boolean get() = !isSubmitting && nickname.isNotBlank()
}

sealed interface LoginEvent {
    data class LoggedIn(val needsPermission: Boolean) : LoginEvent
}

/**
 * 상태 전이: Idle → (제출) Submitting → 성공: LoggedIn 이벤트 / 실패: Idle + 오류 문구.
 * 제출 중에는 버튼이 비활성화되어 중복 요청을 막는다.
 */
class LoginViewModel(
    private val guestLogin: GuestLoginUseCase,
    private val permissions: PermissionController,
) : ViewModel() {
    private val state = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = state.asStateFlow()

    private val pending = MutableStateFlow<LoginEvent?>(null)
    val pendingNavigation: StateFlow<LoginEvent?> = pending.asStateFlow()

    fun onNavigationHandled() {
        pending.value = null
    }

    fun onNicknameChange(value: String) {
        // 최대 길이보다 약간 더 받아 두고 검증 문구로 안내한다(입력이 갑자기 막히면 혼란스럽기 때문).
        state.update { it.copy(nickname = value.take(NicknamePolicy.MAX_LENGTH + 4), fieldError = null, submitError = null) }
    }

    fun submit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(isSubmitting = true, fieldError = null, submitError = null) }
        viewModelScope.launch {
            when (val result = guestLogin(current.nickname)) {
                is AppResult.Success -> {
                    state.update { it.copy(isSubmitting = false) }
                    val needsPermission = permissions.status(AppPermission.LOCATION) != PermissionState.GRANTED
                    pending.value = LoginEvent.LoggedIn(needsPermission)
                }
                is AppResult.Failure -> state.update {
                    when (val error = result.error) {
                        is AppError.Validation -> it.copy(isSubmitting = false, fieldError = error.userMessage)
                        else -> it.copy(isSubmitting = false, submitError = error.userMessage)
                    }
                }
            }
        }
    }
}
