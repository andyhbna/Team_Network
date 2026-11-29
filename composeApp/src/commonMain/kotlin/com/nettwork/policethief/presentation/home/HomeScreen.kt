package com.nettwork.policethief.presentation.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.nettwork.policethief.presentation.components.OutlinedCard16
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nettwork.policethief.domain.model.PlayerLocation
import com.nettwork.policethief.platform.map.GameMap
import com.nettwork.policethief.platform.map.GameMapState
import com.nettwork.policethief.platform.map.MapMarker
import com.nettwork.policethief.platform.map.MarkerKind
import com.nettwork.policethief.presentation.components.MockBadge
import com.nettwork.policethief.presentation.components.PrimaryActionButton
import com.nettwork.policethief.presentation.components.ScreenContainer
import com.nettwork.policethief.presentation.components.SecondaryActionButton
import com.nettwork.policethief.presentation.components.SectionCard
import com.nettwork.policethief.presentation.components.SettingsIconButton
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.presentation.theme.LocalDimens
import com.nettwork.policethief.shared.geo.GeoPoint
import com.nettwork.policethief.shared.rules.GameRules
import org.koin.compose.viewmodel.koinViewModel

/** S-04 홈. 상단: 닉네임·설정 / 중간: 매칭 준비 상태·미니 지도 / 하단 엄지 영역: [매칭 찾기] 72dp. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    onStartMatchmaking: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPermissions: () -> Unit,
    onResumeGame: (ResumeTarget) -> Unit = {},
    viewModel: HomeViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // 앱 재실행·재접속: 서버에 진행 중인 경기가 있으면 홈이 아니라 그 경기 화면으로 돌아간다(지시서 24.3).
    androidx.compose.runtime.LaunchedEffect(viewModel) { viewModel.resume.collect(onResumeGame) }
    // 권한 안내·시스템 설정에서 돌아오면 준비 상태 줄을 다시 계산한다.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshPermissions() }
    val canMatch = state.canStartMatching
    ScreenContainer(Modifier.safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            val nickname = state.user?.nickname
            // 닉네임 첫 글자 아바타(장식이라 읽지 않는다. 닉네임 글자가 바로 옆에 있다).
            Box(
                Modifier.size(44.dp).background(AppColors.PoliceContainer, CircleShape).border(1.dp, AppColors.Police, CircleShape)
                    .clearAndSetSemantics { },
                contentAlignment = Alignment.Center,
            ) {
                Text(nickname?.take(1)?.uppercase() ?: "?", style = MaterialTheme.typography.titleMedium, color = AppColors.PoliceText)
            }
            Spacer(Modifier.size(12.dp))
            Text(
                text = nickname ?: "사용자 정보 없음",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).testTag("homeNickname"),
            )
            SettingsIconButton(onClick = onOpenSettings, modifier = Modifier.testTag("openSettingsButton"))
        }
        if (state.isDevBuild && (state.isMockLocation || state.isMockGame)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.isMockLocation) MockBadge("테스트 좌표 사용 중")
                if (state.isMockGame) MockBadge("게임 화면 = MOCK")
            }
        }
        ReadinessCard(state, viewModel, onOpenPermissions)
        HomeMap(state.location, dimmed = !canMatch, modifier = Modifier.weight(1f).fillMaxWidth())
        Text(
            text = if (canMatch) "${GameRules.PLAYERS_PER_GAME}명이 모이면 바로 시작해요 · 약 30분"
            else "서버 연결이 돌아오면 매칭할 수 있습니다",
            style = MaterialTheme.typography.bodyMedium,
            color = if (canMatch) MaterialTheme.colorScheme.onSurfaceVariant else AppColors.Error,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().testTag("matchingCaption"),
        )
        PrimaryActionButton(
            text = "매칭 시작",
            onClick = onStartMatchmaking,
            height = LocalDimens.current.homePrimaryButton,
            enabled = canMatch,
            modifier = Modifier.testTag("startMatchmaking"),
        )
        Spacer(Modifier.height(8.dp))
    }
}

/** "매칭 준비 상태" 3줄(서버·위치·권한). 문제가 있는 줄만 색이 바뀌고, 해결 버튼은 카드 아래 같은 자리에 붙는다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessCard(state: HomeUiState, viewModel: HomeViewModel, onOpenPermissions: () -> Unit) {
    val server = state.server
    val location = state.location
    val serverDown = server is ServerUiState.Offline
    val locationFailed = location is LocationUiState.Failed
    val permissionMissing = !state.locationPermissionGranted || !state.cameraPermissionGranted
    val ready = !serverDown && !locationFailed && !permissionMissing &&
        server is ServerUiState.Online && location is LocationUiState.Available
    OutlinedCard16(Modifier.testTag("readinessCard")) {
        // 상태 카드 머리: 점 + 작은 라벨 + 한 줄 요약(색만으로 구분하지 않도록 글자도 바뀐다).
        Row(verticalAlignment = Alignment.CenterVertically) {
            val headColor = if (ready) AppColors.Success else if (serverDown || locationFailed) AppColors.Error else AppColors.Jail
            Box(Modifier.size(12.dp).background(headColor, CircleShape))
            Spacer(Modifier.size(10.dp))
            Column {
                Text(
                    "내 주변 ${GameRules.MATCH_RADIUS_METERS.toInt()}m",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    if (ready) "매칭 준비 완료" else if (serverDown || locationFailed || permissionMissing) "준비가 더 필요해요" else "준비 상태를 확인하는 중…",
                    style = MaterialTheme.typography.titleMedium,
                    color = headColor,
                )
            }
        }
        when (server) {
            ServerUiState.Checking -> ReadinessLine("서버 확인 중…", AppColors.TextSecondary, problem = false)
            is ServerUiState.Online -> ReadinessLine("서버 연결됨", AppColors.Success, problem = false)
            is ServerUiState.Offline -> ReadinessLine(
                if (server.retrying) "서버에 다시 연결하는 중…" else "서버에 연결하지 못했습니다",
                AppColors.Error,
                problem = true,
            )
        }
        when (location) {
            LocationUiState.Idle, LocationUiState.Loading -> ReadinessLine("위치 확인 중…", AppColors.TextSecondary, problem = false)
            is LocationUiState.Available ->
                ReadinessLine("위치 확인됨 · 정확도 ±${location.location.accuracyMeters.toInt()}m", AppColors.Success, problem = false)
            is LocationUiState.Failed -> {
                ReadinessLine("위치를 확인하지 못했습니다", AppColors.Error, problem = true)
                Text(location.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            !state.locationPermissionGranted -> ReadinessLine(
                if (state.cameraPermissionGranted) "위치 권한 필요" else "위치·카메라 권한 필요",
                AppColors.Error,
                problem = true,
            )
            !state.cameraPermissionGranted -> ReadinessLine("카메라 권한 필요 (QR 스캔용)", AppColors.Jail, problem = true)
            else -> ReadinessLine("위치·카메라 권한 허용", AppColors.Success, problem = false)
        }
        if (serverDown || locationFailed || permissionMissing) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (serverDown) SecondaryActionButton("다시 연결", viewModel::refreshServer, Modifier.testTag("reconnectServer"))
                if (locationFailed) SecondaryActionButton("위치 다시 확인", viewModel::refreshLocation)
                if (permissionMissing) SecondaryActionButton("권한 허용", onOpenPermissions, Modifier.testTag("grantPermissions"))
            }
        }
    }
}

/** 상태 점 + 문구. 문제가 있는 줄은 문구도 같은 색으로 바꿔 색 점을 못 보는 경우에도 눈에 띄게 한다. */
@Composable
private fun ReadinessLine(text: String, color: Color, problem: Boolean) {
    Row(Modifier.heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(color, CircleShape))
        Spacer(Modifier.size(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = if (problem) color else MaterialTheme.colorScheme.onSurface,
            modifier = if (problem) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
        )
    }
}

/** 내 위치 미니 지도. 위치를 아직 모르면 자리만 잡아 두어 화면이 흔들리지 않게 한다. */
@Composable
private fun HomeMap(location: LocationUiState, dimmed: Boolean, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(14.dp)
    val shown: PlayerLocation? = when (location) {
        is LocationUiState.Available -> location.location
        is LocationUiState.Failed -> location.lastKnown
        else -> null
    }
    Box(modifier.heightIn(min = 120.dp).clip(shape).background(AppColors.Surface).alpha(if (dimmed) 0.45f else 1f)) {
        if (shown != null) {
            val me = GeoPoint(shown.latitude, shown.longitude)
            GameMap(
                state = GameMapState(center = me, markers = listOf(MapMarker("me", me, "나", MarkerKind.ME))),
                modifier = Modifier.fillMaxSize().testTag("homeMap"),
            )
        } else {
            Text(
                if (location is LocationUiState.Failed) "위치를 알 수 없어 지도를 보여 줄 수 없습니다" else "내 위치를 찾는 중…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
