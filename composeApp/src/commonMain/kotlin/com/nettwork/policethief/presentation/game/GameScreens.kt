package com.nettwork.policethief.presentation.game

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nettwork.policethief.domain.model.GamePlayer
import com.nettwork.policethief.platform.PlatformBackHandler
import com.nettwork.policethief.platform.map.GameMap
import com.nettwork.policethief.platform.map.GameMapState
import com.nettwork.policethief.platform.map.MapMarker
import com.nettwork.policethief.platform.map.MarkerKind
import kotlinx.coroutines.delay
import com.nettwork.policethief.presentation.components.AlertSlot
import com.nettwork.policethief.presentation.components.LinearBar
import com.nettwork.policethief.presentation.components.OutlinedCard16
import com.nettwork.policethief.presentation.components.QrIcon
import com.nettwork.policethief.presentation.components.StatusChip
import com.nettwork.policethief.presentation.components.ConfirmDialog
import com.nettwork.policethief.presentation.components.EmptyState
import com.nettwork.policethief.presentation.components.ErrorState
import com.nettwork.policethief.presentation.components.LoadingState
import com.nettwork.policethief.presentation.components.MockBadge
import com.nettwork.policethief.presentation.components.NoticeBanner
import com.nettwork.policethief.presentation.components.PrimaryActionButton
import com.nettwork.policethief.presentation.components.RoleBadge
import com.nettwork.policethief.presentation.components.ScreenContainer
import com.nettwork.policethief.presentation.components.ScreenTitle
import com.nettwork.policethief.presentation.components.SecondaryActionButton
import com.nettwork.policethief.presentation.components.SectionCard
import com.nettwork.policethief.presentation.components.formatClockTime
import com.nettwork.policethief.presentation.components.formatMeters
import com.nettwork.policethief.presentation.components.formatRemaining
import com.nettwork.policethief.presentation.prepare.toMarker
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.presentation.theme.LocalDimens
import com.nettwork.policethief.shared.geo.GeoPoint
import com.nettwork.policethief.shared.model.GameEndReason
import com.nettwork.policethief.shared.model.GameResult
import com.nettwork.policethief.shared.model.PlayerRole
import com.nettwork.policethief.shared.model.PlayerStatus
import com.nettwork.policethief.shared.rules.GameRules
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * S-08 경찰 지도 / S-09 도둑 지도. 같은 지도 구조를 쓰되 보이는 참가자와 하단 조작이 역할마다 다르다(보고서 3.2).
 * 실제 역할은 서버(현재 Mock) 응답의 내 역할을 따른다. [expectedRole] 은 로딩 중 제목 표시에만 쓴다.
 */
@Composable
fun GameMapScreen(
    gameId: String,
    expectedRole: PlayerRole,
    onOpenQrScan: () -> Unit,
    onOpenMyQr: () -> Unit,
    onOpenEscort: () -> Unit,
    onOpenPowerSave: () -> Unit,
    onGameEnded: () -> Unit,
) {
    val viewModel: GameMapViewModel = koinViewModel(key = "map-$gameId") { parametersOf(gameId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showLeaveDialog by remember { mutableStateOf(false) }
    var showMockPanel by remember { mutableStateOf(false) }
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                GameMapEvent.GameEnded -> onGameEnded()
                GameMapEvent.OpenPowerSave -> onOpenPowerSave()
            }
        }
    }
    PlatformBackHandler(enabled = true) { showLeaveDialog = true }
    if (showLeaveDialog) {
        ConfirmDialog(
            title = "게임에서 나갈까요?",
            message = "게임에서 나가면 실격 처리되고 경기가 종료됩니다.",
            confirmLabel = "게임 나가기",
            onConfirm = { showLeaveDialog = false; viewModel.forfeit() },
            dismissLabel = "계속하기",
            onDismiss = { showLeaveDialog = false },
        )
    }

    val role = state.me?.role ?: expectedRole
    val connectionLost = state.connectionWarningRemainingMillis != null

    // 끊김에서 돌아온 직후 3초 동안만 초록 안내를 보여 준다.
    var showReconnected by remember { mutableStateOf(false) }
    var wasLost by remember { mutableStateOf(false) }
    LaunchedEffect(connectionLost) {
        if (connectionLost) {
            wasLost = true
            showReconnected = false
        } else if (wasLost) {
            wasLost = false
            showReconnected = true
            delay(RECONNECTED_NOTICE_MILLIS)
            showReconnected = false
        }
    }

    ScreenContainer(Modifier.safeDrawingPadding()) {
        // 상단: 역할·남은 시간 카드, 체포/생존 카드, 나가기. 남은 시간이 가장 먼저 읽히게 한다.
        TopCards(state, role) { showLeaveDialog = true }
        when {
            state.isLoading -> LoadingState("경기 정보를 불러오는 중")
            state.loadError != null && state.game == null -> ErrorState(state.loadError!!, onPrimary = viewModel::refresh)
            else -> {
                // 지도 영역: 칩·알림 한 칸·지도. 연결이 끊기면 이 영역 전체를 덮는다.
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        MyStatusArea(state, role)
                        // 도둑은 미션 배너가 따로 있으므로 같은 내용의 알림은 알림 칸에서 뺀다.
                        val alerts = state.alerts(role, showReconnected).filterNot { role == PlayerRole.THIEF && it.message.startsWith("미션") }
                        alerts.firstOrNull()?.let { top ->
                            AlertSlot(top.message, top.color, extraCount = alerts.size - 1, modifier = Modifier.testTag("alertSlot"))
                        }
                        if (showMockPanel) MockPanel(viewModel, role)
                        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp))) {
                            GameMap(state.toMapState(), Modifier.fillMaxSize().testTag("gameMap"))
                            // 지도 위 작은 칩: 다음 구역 축소까지 남은 시간 / 동료 수감 안내.
                            Column(Modifier.align(Alignment.TopStart).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                state.game?.nextZoneShrink?.let {
                                    StatusChip(
                                        "구역 축소까지 ${formatRemaining(it.scheduledAtEpochMillis - state.nowEpochMillis)}",
                                        containerColor = AppColors.Background.copy(alpha = 0.85f),
                                    )
                                }
                                val jailedMate = state.game?.players?.firstOrNull {
                                    role == PlayerRole.THIEF && it.role == PlayerRole.THIEF && it.userId != state.me?.userId && it.status == PlayerStatus.JAILED
                                }
                                if (jailedMate != null && state.me?.status == PlayerStatus.ACTIVE) {
                                    StatusChip(
                                        "${jailedMate.nickname} 수감 중 · 구출하세요",
                                        containerColor = AppColors.JailContainer,
                                        contentColor = AppColors.Jail,
                                    )
                                }
                            }
                            if (state.others.isEmpty() && state.othersError == null) {
                                Text(
                                    "아직 표시할 위치 정보가 없습니다.",
                                    modifier = Modifier.align(Alignment.Center).background(AppColors.Background.copy(alpha = 0.8f)).padding(8.dp),
                                )
                            }
                        }
                    }
                    state.connectionWarningRemainingMillis?.let { remaining ->
                        ConnectionLostOverlay(remaining, state.reconnectAttempt, Modifier.matchParentSize())
                    }
                }
                // 캡션 줄은 덮개 밖에 두어 절전 같은 부가 버튼이 끊김 중에도 눌린다.
                CaptionRow(
                    state = state,
                    role = role,
                    mockToggle = if (viewModel.mockController != null) {
                        MockToggle(showMockPanel) { showMockPanel = !showMockPanel }
                    } else null,
                )
                BottomActions(state, role, connectionLost, onOpenQrScan, onOpenMyQr, onOpenEscort, onOpenPowerSave)
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private const val RECONNECTED_NOTICE_MILLIS = 3_000L

private class MockToggle(val open: Boolean, val onToggle: () -> Unit)

/** 상단 두 카드(역할·남은 시간 / 체포 또는 생존 수) + 나가기. 나가기는 D-02 확인을 거친다. */
@Composable
private fun TopCards(state: GameMapUiState, role: PlayerRole, onLeave: () -> Unit) {
    val police = role == PlayerRole.POLICE
    val accent = if (police) AppColors.PoliceText else AppColors.Thief
    val total = GameRules.THIEF_COUNT
    val survivors = state.game?.players?.count { it.role == PlayerRole.THIEF && it.status == PlayerStatus.ACTIVE } ?: 0
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedCard16(Modifier.weight(1.5f)) {
            Text(
                if (police) "경찰 · 남은 시간" else "도둑 · 버티면 승리",
                style = MaterialTheme.typography.bodySmall,
                color = accent,
            )
            Text(
                formatRemaining(state.remainingMillis),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { contentDescription = "남은 시간 ${formatRemaining(state.remainingMillis)}" },
            )
        }
        OutlinedCard16(Modifier.weight(1f)) {
            Text(if (police) "체포" else "생존", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
            Text(
                "${if (police) state.capturedCount else survivors} / $total",
                style = MaterialTheme.typography.headlineMedium,
                color = accent,
            )
        }
        TextButton(onClick = onLeave, modifier = Modifier.heightIn(min = 48.dp).testTag("leaveButton")) {
            Text("나가기", color = AppColors.Error)
        }
    }
}

/** 도둑에게만 내려오는 진행 중 미션 배너: 제목·남은 시간·진행 막대·힌트. */
@Composable
private fun MissionBanner(mission: com.nettwork.policethief.domain.model.Mission, nowMillis: Long) {
    val total = (mission.deadlineAtEpochMillis - mission.startedAtEpochMillis).coerceAtLeast(1)
    val elapsed = (nowMillis - mission.startedAtEpochMillis).toFloat() / total
    OutlinedCard16(containerColor = AppColors.ThiefContainer, borderColor = AppColors.Thief, modifier = Modifier.testTag("missionBanner")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("미션 · 지정 구역으로 이동", style = MaterialTheme.typography.labelLarge, color = AppColors.Thief, modifier = Modifier.weight(1f))
            Text(formatRemaining(mission.deadlineAtEpochMillis - nowMillis), style = MaterialTheme.typography.titleMedium)
        }
        LinearBar(elapsed, AppColors.Thief)
        Text("지도에 표시된 미션 구역 안으로 들어가세요.", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
    }
}

/** 칩 줄(내 상태·동료·경고·구역). 수감 중인 도둑은 칩 대신 "수감 중" 카드를 보여 준다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MyStatusArea(state: GameMapUiState, role: PlayerRole) {
    val game = state.game ?: return
    val me = state.me
    if (role == PlayerRole.THIEF && me?.status == PlayerStatus.JAILED) {
        Column(
            Modifier.fillMaxWidth().background(AppColors.JailCard, RoundedCornerShape(16.dp)).padding(16.dp).testTag("jailCard"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("수감 중", style = MaterialTheme.typography.labelLarge, color = AppColors.Jail)
            Text("동료 도둑이 내 QR을 스캔하면 구출됩니다.", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (role == PlayerRole.THIEF) {
            me?.let { StatusChip("나 · ${it.status.label()}", containerColor = it.status.chipColors().first, contentColor = it.status.chipColors().second) }
            game.players.filter { it.role == PlayerRole.THIEF && it.userId != me?.userId }.forEach {
                StatusChip("${it.nickname} · ${it.status.label()}", containerColor = it.status.chipColors().first, contentColor = it.status.chipColors().second)
            }
        }
        val warnings = me?.warningCount ?: 0
        val warningText = (if (role == PlayerRole.POLICE) "속도 경고 " else "경고 ") + "$warnings/${GameRules.SPEED_WARNINGS_TO_DISQUALIFY}"
        if (warnings > 0) StatusChip(warningText, containerColor = AppColors.JailContainer, contentColor = AppColors.Jail) else StatusChip(warningText)
        val zone = buildString {
            append("구역 ${game.currentRadiusMeters.toInt()}m")
            game.nextZoneShrink?.let { append(" → ${it.radiusMeters.toInt()}m") }
        }
        StatusChip(zone)
    }
    game.activeMission?.let { if (role == PlayerRole.THIEF) MissionBanner(it, state.nowEpochMillis) }
}

/** 칩 색: 생존은 초록, 호송·수감은 노랑, 실격은 빨강. 색만으로 구분하지 않도록 칩에는 항상 상태 글자가 있다. */
private fun PlayerStatus.chipColors(): Pair<Color, Color> = when (this) {
    PlayerStatus.ACTIVE -> AppColors.SuccessContainer to AppColors.Success
    PlayerStatus.ESCORTED, PlayerStatus.JAILED -> AppColors.JailContainer to AppColors.Jail
    PlayerStatus.ELIMINATED -> AppColors.JailContainer to AppColors.Error
}

/** 지도 아래 작은 줄: 마지막 전송·수신 시각 + 부가 버튼(절전, 개발 모드의 Mock 조작). */
@Composable
private fun CaptionRow(state: GameMapUiState, role: PlayerRole, mockToggle: MockToggle?) {
    val sent = state.lastSentAtEpochMillis?.let { "내 위치 전송 ${formatClockTime(it)}" + if (state.sendError != null) " (최근 전송 실패)" else "" }
        ?: if (state.sendError != null) "위치 전송 실패" else "내 위치 전송 대기 중"
    val received = state.othersReceivedAtEpochMillis?.let { time ->
        (if (role == PlayerRole.POLICE) "도둑 위치 " else "동료 위치 ") + "${formatClockTime(time)} 기준"
    }
    val text = listOfNotNull(if (role == PlayerRole.THIEF) "경찰 위치는 보이지 않습니다" else null, sent, received).joinToString(" · ")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (state.sendError != null) AppColors.Error else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f).testTag("mapCaption"),
        )
        if (mockToggle != null) {
            MockBadge("MOCK 경기")
            TextButton(onClick = mockToggle.onToggle, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (mockToggle.open) "Mock 닫기" else "Mock", color = AppColors.Mock)
            }
        }
    }
}

/** 연결이 끊기면 지도 영역을 덮는 전면 경고. 무효 처리까지 남은 시간을 40sp 로 크게 보여 준다. */
@Composable
private fun ConnectionLostOverlay(remainingMillis: Long, attempt: Int?, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(AppColors.Scrim)
            // 아래 지도가 터치를 받지 않게 막는다.
            .pointerInput(Unit) {}
            .padding(24.dp)
            .semantics { liveRegion = LiveRegionMode.Assertive }
            .testTag("connectionLostOverlay"),
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("서버와 연결이 끊어졌습니다", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        Text(
            formatRemaining(remainingMillis),
            style = MaterialTheme.typography.displayMedium,
            color = AppColors.Error,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("connectionLostCountdown"),
        )
        Text(
            "이 시간 안에 다시 연결되지 않으면\n경기가 무효 처리됩니다.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            if (attempt != null) "재연결 시도 중… (${attempt}회째)" else "재연결 시도 중…",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

fun PlayerStatus.label() = when (this) {
    PlayerStatus.ACTIVE -> "생존"
    PlayerStatus.ESCORTED -> "호송 중"
    PlayerStatus.JAILED -> "수감"
    PlayerStatus.ELIMINATED -> "실격"
}

private fun GameMapUiState.toMapState(): GameMapState {
    val game = game ?: return GameMapState(center = null)
    val center = GeoPoint(game.centerLatitude, game.centerLongitude)
    val meMarker = myLocation?.let { MapMarker("me", GeoPoint(it.latitude, it.longitude), "나", MarkerKind.ME) }
    val mission = game.activeMission
    return GameMapState(
        center = center,
        zoneRadiusMeters = game.currentRadiusMeters,
        jail = center,
        jailRadiusMeters = game.jailRadiusMeters,
        // 오래된(30초 초과) 좌표는 "현재 위치"로 오해하지 않도록 라벨에 마지막 수신 시각을 붙인다.
        markers = listOfNotNull(meMarker) + others.map { location ->
            val marker = location.toMarker(game)
            if (isStale(location)) marker.copy(label = "${marker.label} (${formatClockTime(location.timestampEpochMillis)} 기준)") else marker
        },
        initialZoneRadiusMeters = game.initialRadiusMeters,
        mission = mission?.let { GeoPoint(it.targetLatitude, it.targetLongitude) },
        missionRadiusMeters = mission?.targetRadiusMeters,
    )
}

@Composable
private fun BottomActions(
    state: GameMapUiState,
    role: PlayerRole,
    connectionLost: Boolean,
    onOpenQrScan: () -> Unit,
    onOpenMyQr: () -> Unit,
    onOpenEscort: () -> Unit,
    onOpenPowerSave: () -> Unit,
) {
    val gameButton = LocalDimens.current.gamePrimaryButton
    // 체포·구출 판정은 서버가 하므로 연결이 끊긴 동안은 QR 관련 주 버튼을 잠근다.
    // 절전 모드는 연결이 끊겨도 쓸 수 있다. 폰 울리기는 서버에 해당 API 가 없어 만들지 않는다.
    val powerSave = @Composable { modifier: Modifier ->
        SecondaryActionButton("절전 모드", onOpenPowerSave, modifier.testTag("powerSaveButton"))
    }
    if (connectionLost) {
        if (role == PlayerRole.POLICE) state.escortedThief?.let { SecondaryActionButton("호송 상태 보기", onOpenEscort, Modifier.fillMaxWidth()) }
        PrimaryActionButton("연결되면 다시 쓸 수 있습니다", {}, height = gameButton, enabled = false, modifier = Modifier.testTag("lockedActionButton"))
        powerSave(Modifier.fillMaxWidth())
        return
    }
    if (role == PlayerRole.POLICE) {
        if (state.escortedThief != null) SecondaryActionButton("호송 상태 보기", onOpenEscort, Modifier.fillMaxWidth())
        PrimaryActionButton(
            "QR 스캔해서 체포", onOpenQrScan, height = gameButton, modifier = Modifier.testTag("captureButton"),
            leading = { QrIcon(AppColors.OnAccent) },
        )
        powerSave(Modifier.fillMaxWidth())
    } else if (state.me?.status == PlayerStatus.JAILED) {
        // 수감 중에는 구출 스캔을 할 수 없으니 할 수 있는 행동 하나만 크게 둔다.
        PrimaryActionButton(
            "내 QR 보여주기",
            onOpenMyQr,
            height = LocalDimens.current.homePrimaryButton,
            containerColor = AppColors.Thief,
            contentColor = AppColors.OnThief,
            modifier = Modifier.testTag("myQrButton"),
            leading = { QrIcon(AppColors.OnThief) },
        )
        powerSave(Modifier.fillMaxWidth())
    } else {
        PrimaryActionButton(
            "내 QR 보여주기",
            onOpenMyQr,
            height = gameButton,
            containerColor = AppColors.Thief,
            contentColor = AppColors.OnThief,
            modifier = Modifier.testTag("myQrButton"),
            leading = { QrIcon(AppColors.OnThief) },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.me?.status == PlayerStatus.ACTIVE) {
                SecondaryActionButton("동료 구출 스캔", onOpenQrScan, Modifier.weight(1f).testTag("rescueScanButton"))
            }
            powerSave(Modifier.weight(1f))
        }
    }
}

@Composable
private fun MockPanel(viewModel: GameMapViewModel, role: PlayerRole) {
    SectionCard {
        Text("Mock 조작 (개발 모드 전용 · 실제 서버 판정 아님)", style = MaterialTheme.typography.bodySmall, color = AppColors.Mock)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryActionButton(if (role == PlayerRole.POLICE) "감옥 도착" else "동료 수감됨", viewModel::mockJailArrival)
            SecondaryActionButton("도둑 승리", { viewModel.mockFinish(GameResult.THIEF_WIN, GameEndReason.TIME_OVER_THIEVES_SURVIVED) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryActionButton("경찰 승리", { viewModel.mockFinish(GameResult.POLICE_WIN, GameEndReason.ALL_THIEVES_CAPTURED) })
            SecondaryActionButton("과속 실격", { viewModel.mockFinish(GameResult.INVALID, GameEndReason.PLAYER_DISQUALIFIED_SPEEDING) })
        }
    }
}

/** 호송 중: 담당 도둑, 감옥까지 거리, 10m 이내 도착 안내. 수감 확정은 서버만 한다(보고서 4.5). */
@Composable
fun EscortScreen(gameId: String, onClose: () -> Unit) {
    val viewModel: EscortViewModel = koinViewModel(key = "escort-$gameId") { parametersOf(gameId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ScreenContainer(Modifier.safeDrawingPadding()) {
        Spacer(Modifier.height(16.dp))
        ScreenTitle("호송 중")
        if (viewModel.mockController != null) MockBadge()
        when {
            state.isLoading -> LoadingState("서버 호송 상태 확인 중")
            state.error != null -> ErrorState(state.error!!, onPrimary = viewModel::refresh)
            state.escorted == null -> EmptyState(
                message = "호송 중인 도둑이 없거나 수감이 완료되었습니다.\n지도로 돌아가 체포를 계속하세요.",
            )
            else -> EscortDetails(state.escorted!!, state, viewModel)
        }
        Spacer(Modifier.weight(1f))
        SecondaryActionButton("지도로 돌아가기", onClose, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun EscortDetails(escorted: GamePlayer, state: EscortUiState, viewModel: EscortViewModel) {
    SectionCard {
        Text("호송 대상: ${escorted.nickname}", style = MaterialTheme.typography.titleMedium, color = AppColors.Thief)
        Text(
            state.distanceToJailMeters?.let { "감옥까지 ${formatMeters(it)} (반경 ${state.jailRadiusMeters.toInt()}m 안으로)" } ?: "내 위치를 확인하는 중…",
            style = MaterialTheme.typography.headlineMedium,
        )
        state.escortedDistanceToJailMeters?.let {
            Text("${escorted.nickname} → 감옥 ${formatMeters(it)}", style = MaterialTheme.typography.bodyLarge, color = AppColors.Thief)
        }
        Text("경찰과 도둑 두 사람 모두 감옥 반경 안에 들어오면 서버가 수감을 확정합니다.", style = MaterialTheme.typography.bodyMedium)
        if (state.isInsideJail) NoticeBanner("감옥 도착 확인 중 — 서버 승인 전까지 수감 완료가 아닙니다")
        if (state.jailPendingAtEpochMillis != null) {
            NoticeBanner("GPS 정확도가 낮아 수감 판정을 보류했습니다. 하늘이 보이는 곳에서 잠시 멈춰 GPS 신호를 다시 잡아 주세요.", color = AppColors.Error)
        }
        state.locationError?.let { NoticeBanner("위치 확인 실패: $it", color = AppColors.Error) }
        if (viewModel.mockController != null) SecondaryActionButton("Mock: 서버 수감 확정", viewModel::mockJailArrival)
    }
}

/** 연결이 끊긴 본인은 서버가 보낸 PLAYER_DISCONNECTED 를 받을 수 없으므로 단말에서 직접 경고한다. */
private fun connectionLostMessage(remainingMillis: Long): String =
    "서버와 연결이 끊어졌습니다. 재연결 중… ${GameRules.RECONNECT_GRACE_MILLIS / 60_000}분 안에 다시 연결되지 않으면 " +
        "경기가 무효 처리됩니다. 남은 시간 ${formatRemaining(remainingMillis)}"

/** 절전 모드: 최소 정보만 표시. 화면 아무 곳이나 누르면 지도로 돌아간다. */
@Composable
fun PowerSaveScreen(gameId: String, onClose: () -> Unit) {
    val viewModel: PowerSaveViewModel = koinViewModel(key = "power-$gameId") { parametersOf(gameId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black).clickable(onClickLabel = "지도로 돌아가기", onClick = onClose)
            .safeDrawingPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.Top),
    ) {
        Spacer(Modifier.height(24.dp))
        state.connectionWarningRemainingMillis?.let { NoticeBanner(connectionLostMessage(it), color = AppColors.Error) }
        val roleLabel = when (state.myRole) { PlayerRole.POLICE -> " · 경찰"; PlayerRole.THIEF -> " · 도둑"; null -> "" }
        Text("절전 모드$roleLabel", style = MaterialTheme.typography.titleMedium, color = AppColors.TextSecondary)
        Text(
            state.endsAtEpochMillis?.let { formatRemaining(it - state.nowEpochMillis) } ?: "--:--",
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 64.sp),
            color = AppColors.TextPrimary,
        )
        Text("남은 시간", style = MaterialTheme.typography.bodyMedium, color = AppColors.TextSecondary)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedCard16(Modifier.weight(1f)) {
                Text(if (state.myRole == PlayerRole.THIEF) "내 상태" else "체포", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                Text(
                    if (state.myRole == PlayerRole.THIEF) state.myStatus?.label() ?: "-" else "${state.capturedCount}/${GameRules.THIEF_COUNT}",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            OutlinedCard16(Modifier.weight(1f)) {
                Text("구역 축소까지", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
                Text(
                    state.nextShrinkAtEpochMillis?.let { formatRemaining(it - state.nowEpochMillis) } ?: "--:--",
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
        }
        Text(
            when {
                state.gameEnded -> "경기가 끝났습니다 · 화면을 눌러 결과를 확인하세요"
                state.syncError != null -> "서버 연결 불안정 · ${state.syncError.orEmpty().lineSequence().first()}"
                else -> "서버 연결 정상" + (state.syncedAtEpochMillis?.let { " · ${formatClockTime(it)} 동기화" } ?: "")
            },
            color = if (state.syncError != null) AppColors.Error else AppColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        Text(
            "📍 " + (state.lastSentAtEpochMillis?.let { "위치 공유 중 · 마지막 전송 ${formatClockTime(it)}" } ?: "아직 위치를 전송하지 않았습니다"),
            color = AppColors.TextSecondary,
            textAlign = TextAlign.Center,
        )
        if (state.backgroundSupported) {
            SecondaryActionButton(
                if (state.backgroundRunning) "백그라운드 위치 공유 끄기" else "화면이 꺼져도 위치 공유 켜기",
                viewModel::toggleBackground,
            )
            Text("OS 정책에 따라 15초 주기가 지켜지지 않을 수 있습니다.", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary)
        } else {
            Text("이 플랫폼은 백그라운드 위치 공유를 지원하지 않습니다.", style = MaterialTheme.typography.bodySmall, color = AppColors.Error)
        }
        Text("절전 모드는 지도 그리기와 화면 갱신만 줄입니다. 위치 공유와 경기 알림은 계속됩니다.", style = MaterialTheme.typography.bodySmall, color = AppColors.TextSecondary, textAlign = TextAlign.Center)
        Spacer(Modifier.weight(1f))
        SecondaryActionButton("화면을 눌러 지도 열기", onClose, Modifier.fillMaxWidth())
    }
}
