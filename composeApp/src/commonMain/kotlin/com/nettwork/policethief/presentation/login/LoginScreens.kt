package com.nettwork.policethief.presentation.login

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import com.nettwork.policethief.presentation.components.RadarCircles
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withStateAtLeast
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nettwork.policethief.presentation.components.AppLogo
import com.nettwork.policethief.presentation.components.LoadingState
import com.nettwork.policethief.presentation.components.PrimaryActionButton
import com.nettwork.policethief.presentation.components.ScreenContainer
import com.nettwork.policethief.presentation.components.ScreenTitle
import com.nettwork.policethief.presentation.components.SecondaryActionButton
import com.nettwork.policethief.presentation.components.SectionCard
import com.nettwork.policethief.presentation.components.SettingsIconButton
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.presentation.theme.LocalDimens
import com.nettwork.policethief.shared.rules.NicknamePolicy
import org.koin.compose.viewmodel.koinViewModel

/**
 * 이 화면이 맨 위(RESUMED)일 때만 화면 이동을 실행한다. 설정 화면이 위에 떠 있는 동안 도착한 인증 결과가
 * 설정 화면을 닫아 버리지 않도록, 이동은 ViewModel 상태에 남겨 두었다가 RESUMED가 되면 처리하고 확인(ack)한다.
 * withStateAtLeast 블록은 중간에 취소되지 않으므로 이동과 ack가 함께 실행되어 이벤트가 유실되지 않는다.
 */
@Composable
private fun <T : Any> NavigateWhenResumed(pending: T?, onHandled: () -> Unit, onNavigate: (T) -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestHandled by rememberUpdatedState(onHandled)
    val latestNavigate by rememberUpdatedState(onNavigate)
    LaunchedEffect(pending, lifecycle) {
        if (pending == null) return@LaunchedEffect
        lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {
            latestNavigate(pending)
            latestHandled()
        }
    }
}

@Composable
fun LaunchScreen(
    onLoggedIn: () -> Unit,
    onNeedLogin: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LaunchViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pending by viewModel.pendingNavigation.collectAsState()
    NavigateWhenResumed(pending, viewModel::onNavigationHandled) { event ->
        when (event) {
            LaunchEvent.GoHome -> onLoggedIn()
            LaunchEvent.GoLogin -> onNeedLogin()
        }
    }
    ScreenContainer(Modifier.safeDrawingPadding()) {
        // 서버가 죽어 있어도 설정에 들어갈 수 있어야 한다. 홈과 같은 오른쪽 위 자리.
        TopSettingsRow(onOpenSettings)
        Spacer(Modifier.height(24.dp))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AppLogo(height = 64.dp)
        }
        Spacer(Modifier.height(24.dp))
        when (val s = state) {
            LaunchUiState.Restoring -> LoadingState("로그인 정보를 확인하는 중입니다…")
            is LaunchUiState.Failed -> LaunchFailureCard(s, onRetry = viewModel::restore, onChangeServer = if (viewModel.isDevBuild) onOpenSettings else null)
        }
    }
}

@Composable
private fun TopSettingsRow(onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.weight(1f))
        SettingsIconButton(onClick = onOpenSettings, modifier = Modifier.testTag("openSettingsButton"))
    }
}

/** 시작 실패 카드: 원인 → 할 일 순서. "서버 주소 바꾸기"는 개발 빌드에서만 나온다. */
@Composable
private fun LaunchFailureCard(failure: LaunchUiState.Failed, onRetry: () -> Unit, onChangeServer: (() -> Unit)?) {
    SectionCard(Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
        Text(failure.message, style = MaterialTheme.typography.labelLarge, color = AppColors.Error)
        failure.hint?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        failure.serverUrl?.let {
            Text("현재 서버: $it (개발 빌드에서만 표시)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PrimaryActionButton("다시 시도", onRetry, height = LocalDimens.current.minTouch, modifier = Modifier.testTag("retryLaunch"))
        if (onChangeServer != null) {
            SecondaryActionButton("서버 주소 바꾸기", onChangeServer, Modifier.fillMaxWidth().testTag("changeServerButton"))
        }
    }
}

/** S-01 게스트 로그인. 닉네임만 입력하면 서버가 고유 ID 와 토큰을 발급한다. */
@Composable
fun LoginScreen(
    onLoggedIn: (needsPermission: Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: LoginViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val pending by viewModel.pendingNavigation.collectAsState()
    NavigateWhenResumed(pending, viewModel::onNavigationHandled) { event -> if (event is LoginEvent.LoggedIn) onLoggedIn(event.needsPermission) }
    ScreenContainer(Modifier.safeDrawingPadding()) {
        TopSettingsRow(onOpenSettings)
        // 히어로(희미한 레이더 배경 위 로고+문구)는 남는 공간에 가운데 정렬, 입력·시작 버튼은 항상 아래(엄지 영역)에 둔다.
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            RadarCircles(Modifier.fillMaxWidth().aspectRatio(1f), color = AppColors.Border.copy(alpha = 0.45f))
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AppLogo(height = 40.dp)
                Text(
                    "약속 없이, 지금 있는 곳에서 바로 한 판",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState())) { NicknameInput(state, viewModel) }
        PrimaryActionButton(
            text = if (state.isSubmitting) "로그인 중…" else "게스트로 시작하기",
            onClick = viewModel::submit,
            enabled = state.canSubmit,
            height = LocalDimens.current.homePrimaryButton,
            modifier = Modifier.testTag("loginButton"),
        )
        Text(
            "비밀번호 없이 이 기기에 로그인 정보가 안전하게 저장됩니다. 앱을 삭제하면 계정을 복구할 수 없습니다.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(LocalDimens.current.itemGap))
    }
}

@Composable
private fun NicknameInput(state: LoginUiState, viewModel: LoginViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(LocalDimens.current.itemGap)) {
        Text("닉네임", style = MaterialTheme.typography.labelLarge, color = AppColors.TextSecondary)
        OutlinedTextField(
            value = state.nickname,
            onValueChange = viewModel::onNicknameChange,
            shape = RoundedCornerShape(14.dp),
            placeholder = { Text("예: Hunter99") },
            supportingText = {
                val error = state.fieldError
                Text(
                    error ?: "${NicknamePolicy.MIN_LENGTH}~${NicknamePolicy.MAX_LENGTH}자, 한글·영문·숫자·_ 사용 가능. 같은 닉네임도 서로 다른 계정입니다.",
                    color = if (error != null) AppColors.Error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            isError = state.fieldError != null,
            singleLine = true,
            enabled = !state.isSubmitting,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AppColors.Surface,
                unfocusedContainerColor = AppColors.Surface,
                disabledContainerColor = AppColors.Surface,
                unfocusedBorderColor = AppColors.Border,
                disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                disabledLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { viewModel.submit() }),
            modifier = Modifier.fillMaxWidth().testTag("nicknameField").semantics {
                // 라벨 Text 는 입력 칸과 형제라서, 보조 기술이 칸의 이름을 읽도록 직접 연결한다.
                contentDescription = "닉네임"
                state.fieldError?.let { error(it) }
            },
        )
        state.submitError?.let {
            Text(
                "⚠ $it",
                color = AppColors.Error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive },
            )
        }
    }
}
