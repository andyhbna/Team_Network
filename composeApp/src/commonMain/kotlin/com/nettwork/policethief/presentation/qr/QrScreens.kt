package com.nettwork.policethief.presentation.qr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.nettwork.policethief.presentation.components.OutlinedCard16
import com.nettwork.policethief.presentation.components.PrimaryActionButton
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nettwork.policethief.core.EpochClock
import com.nettwork.policethief.domain.model.AppError
import com.nettwork.policethief.domain.model.AppResult
import com.nettwork.policethief.domain.model.GamePlayer
import com.nettwork.policethief.domain.model.QrScanResult
import com.nettwork.policethief.domain.model.QrToken
import com.nettwork.policethief.domain.repository.AuthRepository
import com.nettwork.policethief.domain.repository.GameRepository
import com.nettwork.policethief.domain.repository.GameSessionRepository
import com.nettwork.policethief.domain.repository.MockGameController
import com.nettwork.policethief.platform.AppPermission
import com.nettwork.policethief.platform.PermissionController
import com.nettwork.policethief.platform.PermissionState
import com.nettwork.policethief.platform.QrCodeImage
import com.nettwork.policethief.platform.QrScannerView
import com.nettwork.policethief.shared.model.GameResult
import com.nettwork.policethief.shared.rules.GameRules
import com.nettwork.policethief.shared.model.ScanRejectReason
import kotlinx.coroutines.flow.filterNotNull
import com.nettwork.policethief.platform.rememberPermissionRequester
import com.nettwork.policethief.presentation.components.ConfirmDialog
import com.nettwork.policethief.presentation.components.EmptyState
import com.nettwork.policethief.presentation.components.ErrorState
import com.nettwork.policethief.presentation.components.LoadingState
import com.nettwork.policethief.presentation.components.MockBadge
import com.nettwork.policethief.presentation.components.NoticeBanner
import com.nettwork.policethief.presentation.components.ScreenContainer
import com.nettwork.policethief.presentation.components.ScreenTitle
import com.nettwork.policethief.presentation.components.SecondaryActionButton
import com.nettwork.policethief.presentation.components.SectionCard
import com.nettwork.policethief.presentation.components.formatClockTime
import com.nettwork.policethief.presentation.game.label
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.shared.model.PlayerRole
import com.nettwork.policethief.shared.model.PlayerStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---------------- S-10 QR 스캔 ----------------

/** 스캔 결과 상태(보고서 4.4). */
sealed interface ScanPhase {
    data object Ready : ScanPhase
    data object Verifying : ScanPhase
    data class Accepted(val message: String, val title: String = "", val targetNickname: String? = null) : ScanPhase
    data class Rejected(val message: String) : ScanPhase

    /** 부분: 인식 후 통신 실패. 서버 판정 대기·미확정. */
    data class Unconfirmed(val message: String, val atEpochMillis: Long) : ScanPhase
}

data class QrScanUiState(
    val me: GamePlayer? = null,
    val loadError: String? = null,
    val cameraPermission: PermissionState = PermissionState.NOT_DETERMINED,
    val phase: ScanPhase = ScanPhase.Ready,
    val showEscortLimitDialog: Boolean = false,
    val lastScannedToken: String? = null,
    val gameEnded: Boolean = false,
) {
    val isPolice: Boolean get() = me?.role == PlayerRole.POLICE
    val title: String get() = if (isPolice) "도둑 QR 스캔" else "동료 구출 QR 스캔"
}

/**
 * QR 스캔. 경찰은 체포(capture), 미체포 도둑은 구출(rescue) 요청을 서버에 보낸다. 판정은 서버가 한다.
 * 카메라는 같은 QR 을 1초에 여러 번 인식하므로, 판정 중이거나 결과를 보여 주는 동안 들어온 인식은 무시한다.
 * 통신 실패 후 [retryLast] 는 같은 requestId 로 다시 보내므로(RemoteGameRepository) 서버가 두 번 체포하지 않는다.
 */
class QrScanViewModel(
    private val gameId: String,
    private val session: GameSessionRepository,
    private val games: GameRepository,
    private val auth: AuthRepository,
    private val permissions: PermissionController,
    private val clock: EpochClock,
    val mockController: MockGameController?,
) : ViewModel() {
    private val state = MutableStateFlow(QrScanUiState(cameraPermission = permissions.status(AppPermission.CAMERA)))
    val uiState: StateFlow<QrScanUiState> = state.asStateFlow()

    init {
        session.start(gameId)
        viewModelScope.launch {
            session.state.filterNotNull().collect { s ->
                if (s.gameId != gameId) return@collect
                val game = s.snapshot?.game
                state.update {
                    it.copy(
                        me = game?.players?.firstOrNull { p -> p.userId == auth.currentUser.value?.userId } ?: it.me,
                        loadError = if (game == null) s.syncError else null,
                        gameEnded = game?.isEnded == true,
                    )
                }
            }
        }
    }

    fun mockTokens(): Map<String, String> = mockController?.sampleTokens(gameId).orEmpty()

    fun refreshPermission() = state.update { it.copy(cameraPermission = permissions.status(AppPermission.CAMERA)) }

    fun onScanned(token: String) {
        val current = state.value
        if (current.phase != ScanPhase.Ready || current.me == null || current.showEscortLimitDialog) return // 중복 요청 방지
        val isPolice = current.isPolice
        state.update { it.copy(phase = ScanPhase.Verifying, lastScannedToken = token) }
        viewModelScope.launch {
            val result = if (isPolice) games.capture(gameId, token) else games.rescue(gameId, token)
            state.update { s ->
                when (result) {
                    is AppResult.Success -> when {
                        result.value.accepted -> s.copy(
                            phase = ScanPhase.Accepted(
                                message = acceptMessage(isPolice, result.value),
                                title = if (isPolice) "체포 성공!" else "구출 성공!",
                                targetNickname = result.value.targetNickname,
                            ),
                        )
                        result.value.rejectReason == ScanRejectReason.ESCORT_LIMIT -> s.copy(phase = ScanPhase.Ready, showEscortLimitDialog = true)
                        else -> s.copy(phase = ScanPhase.Rejected(rejectMessage(result.value.rejectReason)))
                    }
                    is AppResult.Failure -> when (result.error) {
                        is AppError.Network -> s.copy(phase = ScanPhase.Unconfirmed("서버 판정 대기·미확정", clock.nowMillis()))
                        else -> s.copy(phase = ScanPhase.Rejected(result.error.userMessage))
                    }
                }
            }
            if (result is AppResult.Success) session.refresh()
        }
    }

    /** 통신 실패 후 같은 토큰으로 재검증(같은 requestId 로 보내므로 서버가 중복 처리하지 않는다). */
    fun retryLast() {
        state.value.lastScannedToken?.let {
            state.update { s -> s.copy(phase = ScanPhase.Ready) }
            onScanned(it)
        }
    }

    fun resetScan() = state.update { it.copy(phase = ScanPhase.Ready) }

    fun dismissEscortDialog() = state.update { it.copy(showEscortLimitDialog = false) }

    private fun acceptMessage(isPolice: Boolean, result: QrScanResult): String {
        val name = result.targetNickname ?: "대상"
        return when {
            isPolice && result.gameResult == GameResult.POLICE_WIN -> "$name 체포! 도둑 2명을 모두 잡아 경찰이 승리했습니다."
            isPolice -> {
                val jail = session.state.value?.snapshot?.game?.jailRadiusMeters ?: GameRules.JAIL_RADIUS_METERS
                "감옥(구역 중심 반경 ${jail.toInt()}m 안)까지 함께 이동하세요. 호송은 자동으로 시작됩니다."
            }
            else -> "$name 구출 성공! 동료가 다시 자유로워졌습니다."
        }
    }

    private fun rejectMessage(reason: ScanRejectReason?) = when (reason) {
        ScanRejectReason.OTHER_GAME -> "다른 경기의 QR 입니다."
        ScanRejectReason.ALREADY_CAPTURED -> "이미 체포된 도둑입니다."
        ScanRejectReason.TARGET_ESCORTED -> "호송 중인 도둑은 구출할 수 없습니다."
        ScanRejectReason.TARGET_NOT_JAILED -> "수감된 동료만 구출할 수 있습니다."
        ScanRejectReason.NOT_ALLOWED -> "지금은 이 스캔 권한이 없습니다."
        ScanRejectReason.SELF_SCAN -> "자신의 QR 은 스캔할 수 없습니다."
        ScanRejectReason.RESCUER_NOT_ACTIVE -> "체포된 상태에서는 동료를 구출할 수 없습니다."
        ScanRejectReason.GAME_NOT_PLAYING -> "경기가 진행 중이 아닙니다."
        ScanRejectReason.ESCORT_LIMIT -> "이미 도둑 1명을 호송 중입니다."
        ScanRejectReason.INVALID_TOKEN, null -> "유효하지 않은 QR 입니다."
    }
}

@Composable
fun QrScanScreen(gameId: String, onClose: () -> Unit) {
    val viewModel: QrScanViewModel = koinViewModel(key = "scan-$gameId") { parametersOf(gameId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val requestCamera = rememberPermissionRequester(AppPermission.CAMERA) { viewModel.refreshPermission() }
    if (state.showEscortLimitDialog) {
        ConfirmDialog(
            title = "이미 도둑 1명을 호송 중입니다.",
            message = "감옥에 수감한 뒤 다시 체포할 수 있습니다.",
            confirmLabel = "확인",
            onConfirm = viewModel::dismissEscortDialog,
            dismissLabel = null,
            onDismiss = viewModel::dismissEscortDialog,
        )
    }
    ScreenContainer(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
        // 상단 바: 닫기 X + 제목. X 는 48dp 터치 영역에 "닫기" 설명을 단다(플래시는 이 앱의 플랫폼 훅이 없어 두지 않는다).
        androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = "닫기" },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(Modifier.size(18.dp)) {
                    drawLine(AppColors.TextPrimary, Offset(0f, 0f), Offset(size.width, size.height), 2.dp.toPx(), StrokeCap.Round)
                    drawLine(AppColors.TextPrimary, Offset(size.width, 0f), Offset(0f, size.height), 2.dp.toPx(), StrokeCap.Round)
                }
            }
            Spacer(Modifier.width(4.dp))
            ScreenTitle(state.title)
        }
        if (viewModel.mockController != null) MockBadge("MOCK 판정 — 실제 서버 검증 아님")
        state.loadError?.let { ErrorState(it, primaryLabel = "닫기", onPrimary = onClose) }

        // 카메라 미리보기 영역 + 초록 모서리 괄호 프레임
        Box(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)).background(AppColors.Surface),
            contentAlignment = Alignment.Center,
        ) {
            when {
                state.gameEnded -> Text("경기가 끝나 더 이상 스캔할 수 없습니다.", textAlign = TextAlign.Center, modifier = Modifier.padding(16.dp))
                state.cameraPermission == PermissionState.GRANTED -> QrScannerView(onScanned = viewModel::onScanned, modifier = Modifier.fillMaxWidth().aspectRatio(1f))
                else -> EmptyState(message = "QR 스캔에는 카메라 권한이 필요합니다.", actionLabel = "카메라 권한 요청", onAction = requestCamera)
            }
            Canvas(Modifier.fillMaxSize().padding(28.dp).clearAndSetSemantics { }) {
                val len = size.minDimension * 0.18f
                val stroke = 4.dp.toPx()
                fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                    drawLine(AppColors.Success, Offset(x, y), Offset(x + dx * len, y), stroke, StrokeCap.Round)
                    drawLine(AppColors.Success, Offset(x, y), Offset(x, y + dy * len), stroke, StrokeCap.Round)
                }
                corner(0f, 0f, 1f, 1f); corner(size.width, 0f, -1f, 1f)
                corner(0f, size.height, 1f, -1f); corner(size.width, size.height, -1f, -1f)
            }
        }

        when (val phase = state.phase) {
            ScanPhase.Ready -> Text(
                if (state.isPolice) "도둑의 화면에 뜬 QR을 프레임 안에 맞춰주세요" else "수감된 동료의 화면에 뜬 QR을 프레임 안에 맞춰주세요",
                style = MaterialTheme.typography.bodyLarge,
                color = AppColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            ScanPhase.Verifying -> LoadingState("서버에서 확인 중")
            is ScanPhase.Accepted -> {
                OutlinedCard16(containerColor = AppColors.SuccessContainer, borderColor = AppColors.Success, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(28.dp).clearAndSetSemantics { }) {
                            drawCircle(AppColors.Success)
                            val p = androidx.compose.ui.graphics.Path().apply {
                                moveTo(size.width * 0.28f, size.height * 0.52f)
                                lineTo(size.width * 0.44f, size.height * 0.68f)
                                lineTo(size.width * 0.74f, size.height * 0.34f)
                            }
                            drawPath(p, AppColors.Background, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(phase.title.ifEmpty { "처리 완료" }, style = MaterialTheme.typography.titleMedium, color = AppColors.Success)
                    }
                    phase.targetNickname?.let { Text("$it · 서버 확인 완료", style = MaterialTheme.typography.bodyLarge) }
                    Text(phase.message, style = MaterialTheme.typography.bodyMedium, color = AppColors.TextSecondary)
                }
                PrimaryActionButton(
                    "지도로 돌아가기", onClose,
                    containerColor = AppColors.Success, contentColor = AppColors.Background,
                )
            }
            is ScanPhase.Rejected -> ErrorState(phase.message, primaryLabel = "다시 스캔", onPrimary = viewModel::resetScan)
            is ScanPhase.Unconfirmed -> {
                NoticeBanner("${phase.message} · 처리 시각 ${formatClockTime(phase.atEpochMillis)}")
                SecondaryActionButton("다시 확인", viewModel::retryLast, Modifier.fillMaxWidth())
            }
        }

        val tokens = viewModel.mockTokens()
        if (tokens.isNotEmpty() && state.phase == ScanPhase.Ready) {
            SectionCard {
                Text("Mock 스캔 시뮬레이션 (개발 모드)", style = MaterialTheme.typography.bodySmall, color = AppColors.Mock)
                tokens.forEach { (label, token) -> SecondaryActionButton("스캔: $label", { viewModel.onScanned(token) }, Modifier.fillMaxWidth()) }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

// ---------------- S-11 내 QR ----------------

sealed interface MyQrUiState {
    data object Loading : MyQrUiState
    data class Failed(val message: String) : MyQrUiState
    data class Ready(val token: QrToken, val myStatus: PlayerStatus?) : MyQrUiState
}

/** 내 QR: 서버가 발급한 경기 전용 고정 토큰. 내 상태(체포·수감)는 동기화 상태에서 실시간으로 바꿔 보여 준다. */
class MyQrViewModel(
    private val gameId: String,
    private val games: GameRepository,
    private val session: GameSessionRepository,
    private val auth: AuthRepository,
    val isMock: Boolean,
) : ViewModel() {
    private val state = MutableStateFlow<MyQrUiState>(MyQrUiState.Loading)
    val uiState: StateFlow<MyQrUiState> = state.asStateFlow()

    init {
        session.start(gameId)
        load()
        viewModelScope.launch {
            session.state.filterNotNull().collect { s ->
                val status = s.snapshot?.game?.players?.firstOrNull { it.userId == auth.currentUser.value?.userId }?.status
                state.update { current -> if (current is MyQrUiState.Ready) current.copy(myStatus = status) else current }
                // 경기가 끝나면 서버가 토큰을 폐기하므로 화면에서도 QR 을 내린다.
                if (s.snapshot?.game?.isEnded == true) state.value = MyQrUiState.Failed("경기가 끝나 QR 이 더 이상 유효하지 않습니다.")
            }
        }
    }

    fun load() {
        state.value = MyQrUiState.Loading
        viewModelScope.launch {
            state.value = when (val token = games.myQrToken(gameId)) {
                is AppResult.Success -> {
                    val status = session.state.value?.snapshot?.game?.players?.firstOrNull { it.userId == auth.currentUser.value?.userId }?.status
                    MyQrUiState.Ready(token.value, status)
                }
                is AppResult.Failure -> MyQrUiState.Failed(token.error.userMessage)
            }
        }
    }
}

/** 도둑 개인 QR. 수감 중에도 열 수 있다(동료가 구출 스캔). 경기 동안 고정된 토큰이다. */
@Composable
fun MyQrScreen(gameId: String, onClose: () -> Unit) {
    val viewModel: MyQrViewModel = koinViewModel(key = "myqr-$gameId") { parametersOf(gameId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ScreenContainer(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())) {
        Spacer(Modifier.height(16.dp))
        ScreenTitle("내 QR")
        if (viewModel.isMock) MockBadge()
        when (val s = state) {
            MyQrUiState.Loading -> LoadingState("QR 을 불러오는 중")
            is MyQrUiState.Failed -> ErrorState("QR 을 받지 못했습니다.\n${s.message}", primaryLabel = "다시 조회", onPrimary = viewModel::load)
            is MyQrUiState.Ready -> {
                s.myStatus?.let { Text("내 상태: ${it.label()}", style = MaterialTheme.typography.titleMedium) }
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    QrCodeImage(
                        content = s.token.token,
                        contentDescription = "내 QR 코드. 경찰 또는 동료 도둑에게 보여 주세요.",
                        modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().aspectRatio(1f),
                    )
                }
                Text(
                    "경찰이 스캔하면 체포, 수감 중일 때 동료 도둑이 스캔하면 구출됩니다. 판정은 서버가 합니다.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        SecondaryActionButton("지도로 돌아가기", onClose, Modifier.fillMaxWidth())
    }
}
