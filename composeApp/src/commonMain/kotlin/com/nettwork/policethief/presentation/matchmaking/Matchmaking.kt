package com.nettwork.policethief.presentation.matchmaking

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import com.nettwork.policethief.presentation.components.Eyebrow
import com.nettwork.policethief.presentation.components.OutlinedCard16
import com.nettwork.policethief.presentation.components.RadarCircles
import com.nettwork.policethief.presentation.components.SegmentedProgress
import com.nettwork.policethief.presentation.theme.AppColors
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.nettwork.policethief.core.EpochClock
import com.nettwork.policethief.domain.model.AppError
import com.nettwork.policethief.domain.model.AppResult
import com.nettwork.policethief.domain.model.LocationFailureReason
import com.nettwork.policethief.domain.repository.LocationRepository
import com.nettwork.policethief.domain.repository.MatchmakingRepository
import com.nettwork.policethief.domain.usecase.locationReason
import com.nettwork.policethief.platform.PlatformBackHandler
import com.nettwork.policethief.presentation.components.ConfirmDialog
import com.nettwork.policethief.presentation.components.EmptyState
import com.nettwork.policethief.presentation.components.ErrorState
import com.nettwork.policethief.presentation.components.LoadingState
import com.nettwork.policethief.presentation.components.MockBadge
import com.nettwork.policethief.presentation.components.NoticeBanner
import com.nettwork.policethief.presentation.components.ScreenContainer
import com.nettwork.policethief.presentation.components.ScreenTitle
import com.nettwork.policethief.presentation.components.SecondaryActionButton
import com.nettwork.policethief.presentation.components.formatRemaining
import com.nettwork.policethief.shared.model.MatchmakingStatus
import com.nettwork.policethief.shared.rules.GameRules
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** S-05 상태(보고서 4.1: 기본·로딩·비어 있음·오류·부분). */
sealed interface MatchmakingUiState {
    /** 로딩: 위치 조회·대기열 등록 중. */
    data object Locating : MatchmakingUiState

    /** 기본: 4명 미만 대기. dropped = true 면 부분 상태("참가자가 나가 n/4명"). */
    data class Waiting(val count: Int, val elapsedMillis: Long, val dropped: Boolean, val remainingMillis: Long = 0) : MatchmakingUiState

    /** 비어 있음: 10분 내 참가자 확보 실패. */
    data object TimedOut : MatchmakingUiState

    data class Failed(val message: String, val needsLocationSettings: Boolean) : MatchmakingUiState
}

sealed interface MatchmakingEvent {
    data class Matched(val gameId: String) : MatchmakingEvent
    data object Exit : MatchmakingEvent
}

class MatchmakingViewModel(
    private val matchmaking: MatchmakingRepository,
    private val locations: LocationRepository,
    private val clock: EpochClock,
    val isMock: Boolean,
) : ViewModel() {
    private val state = MutableStateFlow<MatchmakingUiState>(MatchmakingUiState.Locating)
    val uiState: StateFlow<MatchmakingUiState> = state.asStateFlow()

    private val eventChannel = Channel<MatchmakingEvent>(Channel.BUFFERED)
    val events: Flow<MatchmakingEvent> = eventChannel.receiveAsFlow()

    private var watchJob: Job? = null

    init {
        start()
    }

    fun start() {
        watchJob?.cancel()
        state.value = MatchmakingUiState.Locating
        watchJob = viewModelScope.launch {
            val location = when (val result = locations.fetchCurrentLocation()) {
                is AppResult.Success -> result.value
                is AppResult.Failure -> {
                    val reason = result.error.locationReason()
                    state.value = MatchmakingUiState.Failed(
                        result.error.userMessage,
                        reason == LocationFailureReason.PERMISSION_DENIED || reason == LocationFailureReason.SERVICE_DISABLED,
                    )
                    return@launch
                }
            }
            val joined = when (val result = matchmaking.join(location)) {
                is AppResult.Success -> result.value
                is AppResult.Failure -> {
                    val error = result.error
                    // 이미 진행 중인 경기가 있으면(앱 재실행 등) 그 경기로 돌아간다.
                    val existing = (error as? AppError.Server)?.takeIf { it.reason == "ALREADY_IN_GAME" }
                        ?.let { (matchmaking.refresh() as? AppResult.Success)?.value?.gameId }
                    if (existing != null) {
                        eventChannel.send(MatchmakingEvent.Matched(existing))
                    } else {
                        state.value = MatchmakingUiState.Failed(error.userMessage, needsLocationSettings = false)
                    }
                    return@launch
                }
            }
            var maxCount = joined.nearbyWaitingCount
            var lastRefresh = 0L
            while (isActive) {
                // WebSocket 알림을 놓쳐도 서버 상태를 따라가도록 3초마다 다시 확인한다.
                if (!isMock && clock.nowMillis() - lastRefresh >= REFRESH_INTERVAL_MILLIS) {
                    matchmaking.refresh()
                    lastRefresh = clock.nowMillis()
                }
                val ticket = matchmaking.ticket.value ?: joined
                val now = clock.nowMillis()
                when {
                    ticket.status == MatchmakingStatus.MATCHED && ticket.gameId != null -> {
                        eventChannel.send(MatchmakingEvent.Matched(ticket.gameId))
                        return@launch
                    }
                    // 만료는 서버가 확정한다(EXPIRED). 서버 응답이 늦어도 화면은 10분이 지나면 실패로 보여 준다.
                    ticket.status == MatchmakingStatus.EXPIRED || (ticket.expiresAtEpochMillis > 0 && now >= ticket.expiresAtEpochMillis) -> {
                        if (ticket.status != MatchmakingStatus.EXPIRED) matchmaking.cancel()
                        state.value = MatchmakingUiState.TimedOut
                        return@launch
                    }
                    ticket.status == MatchmakingStatus.CANCELLED || ticket.status == MatchmakingStatus.IDLE -> {
                        state.value = MatchmakingUiState.Failed("매칭 대기가 종료되었습니다. 다시 시도해 주세요.", needsLocationSettings = false)
                        return@launch
                    }
                    else -> {
                        val dropped = ticket.nearbyWaitingCount < maxCount
                        maxCount = maxOf(maxCount, ticket.nearbyWaitingCount)
                        state.value = MatchmakingUiState.Waiting(
                            count = ticket.nearbyWaitingCount,
                            elapsedMillis = now - ticket.joinedAtEpochMillis,
                            dropped = dropped,
                            remainingMillis = (ticket.expiresAtEpochMillis - now).coerceAtLeast(0),
                        )
                    }
                }
                delay(500)
            }
        }
    }

    private companion object {
        const val REFRESH_INTERVAL_MILLIS = 3_000L
    }

    /** D-01 확인 후 호출. 서버 취소가 확정된 뒤 홈으로 돌아간다. */
    fun cancel() {
        watchJob?.cancel()
        viewModelScope.launch {
            matchmaking.cancel()
            eventChannel.send(MatchmakingEvent.Exit)
        }
    }
}

@Composable
fun MatchmakingScreen(
    onMatched: (gameId: String) -> Unit,
    onExit: () -> Unit,
    onOpenPermissions: () -> Unit,
    viewModel: MatchmakingViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showCancelDialog by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MatchmakingEvent.Matched -> onMatched(event.gameId)
                MatchmakingEvent.Exit -> onExit()
            }
        }
    }
    val waiting = state is MatchmakingUiState.Waiting || state is MatchmakingUiState.Locating
    PlatformBackHandler(enabled = waiting) { showCancelDialog = true }
    if (showCancelDialog) {
        ConfirmDialog(
            title = "매칭을 취소할까요?",
            message = null,
            confirmLabel = "매칭 취소",
            onConfirm = { showCancelDialog = false; viewModel.cancel() },
            dismissLabel = "계속 기다리기",
            onDismiss = { showCancelDialog = false },
        )
    }

    ScreenContainer(Modifier.safeDrawingPadding()) {
        Spacer(Modifier.height(16.dp))
        Eyebrow("MATCHING")
        ScreenTitle("주변 플레이어 찾는 중")
        if (viewModel.isMock) MockBadge("MOCK 매칭 — 가상 참가자 3명이 자동 입장합니다")
        Text(
            "반경 ${GameRules.MATCH_RADIUS_METERS.toInt()}m 안에서 ${GameRules.PLAYERS_PER_GAME}명이 모이면 바로 시작해요",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        when (val s = state) {
            MatchmakingUiState.Locating -> LoadingState("현재 위치 확인 중")
            is MatchmakingUiState.Waiting -> {
                if (s.dropped) NoticeBanner("참가자가 나가 ${s.count}/${GameRules.PLAYERS_PER_GAME}명이에요. 남은 시간 동안 다시 찾습니다.")
                // 레이더: 동심원 + 부채꼴 + 가운데 내 위치 점. 움직임 없이 그려 모션 줄이기 설정과 충돌하지 않는다.
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxHeight().aspectRatio(1f).clearAndSetSemantics { contentDescription = "주변 반경 ${GameRules.MATCH_RADIUS_METERS.toInt()}미터를 찾는 중" }) {
                        RadarCircles(Modifier.fillMaxSize(), rings = 3)
                        Canvas(Modifier.fillMaxSize()) {
                            drawArc(
                                AppColors.Police.copy(alpha = 0.22f),
                                startAngle = -60f, sweepAngle = 60f, useCenter = true,
                            )
                            drawCircle(AppColors.Police, radius = 7.dp.toPx())
                            drawCircle(AppColors.Police.copy(alpha = 0.3f), radius = 14.dp.toPx())
                        }
                        Text(
                            "${GameRules.MATCH_RADIUS_METERS.toInt()}m",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                        )
                    }
                }
                Text(
                    "매칭 전에는 다른 사람의 위치를 표시하지 않아요",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedCard16 {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${s.count}", style = MaterialTheme.typography.displayMedium, color = AppColors.PoliceText)
                        Text(
                            " / ${GameRules.PLAYERS_PER_GAME}명",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 6.dp).weight(1f),
                        )
                        Text(
                            "대기 ${formatRemaining(s.elapsedMillis)} · 최대 ${GameRules.MATCH_TIMEOUT_MILLIS / 60_000}분",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    SegmentedProgress(
                        filled = s.count, segments = GameRules.PLAYERS_PER_GAME, color = AppColors.Police,
                        modifier = Modifier.semantics { contentDescription = "${GameRules.PLAYERS_PER_GAME}명 중 ${s.count}명 모임" },
                    )
                }
                SecondaryActionButton("매칭 취소", { showCancelDialog = true }, Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
            }
            MatchmakingUiState.TimedOut -> {
                EmptyState(message = "10분 내 참가자를 찾지 못했어요.", actionLabel = "다시 찾기", onAction = viewModel::start)
                SecondaryActionButton("홈으로", onExit, Modifier.fillMaxWidth())
            }
            is MatchmakingUiState.Failed -> ErrorState(
                message = s.message,
                primaryLabel = "다시 시도",
                onPrimary = viewModel::start,
                secondaryLabel = if (s.needsLocationSettings) "위치 설정 열기" else "홈으로",
                onSecondary = if (s.needsLocationSettings) onOpenPermissions else onExit,
            )
        }
    }
}
