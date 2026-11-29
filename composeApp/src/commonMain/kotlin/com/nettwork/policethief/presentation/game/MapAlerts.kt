package com.nettwork.policethief.presentation.game

import androidx.compose.ui.graphics.Color
import com.nettwork.policethief.presentation.components.formatClockTime
import com.nettwork.policethief.presentation.components.formatRemaining
import com.nettwork.policethief.presentation.theme.AppColors
import com.nettwork.policethief.shared.model.GameStatus
import com.nettwork.policethief.shared.model.PlayerRole
import com.nettwork.policethief.shared.model.PlayerStatus

/** 지도 화면 알림의 종류. 선언 순서가 곧 우선순위다(앞이 더 급함). */
enum class MapAlertKind {
    /** 끊김에서 막 돌아온 3초짜리 안내. 끊김의 반대 상황이라 가장 먼저 보여 준다. */
    RECONNECTED,
    CONNECTION_LOST,
    OUT_OF_ZONE,
    MY_LOCATION_ERROR,
    OFFLINE_OR_STALE,

    /** 준비 중·호송·미션 같은 안내. */
    NOTICE,
}

data class MapAlert(val kind: MapAlertKind, val message: String, val color: Color)

/**
 * 지금 보여 줄 알림을 우선순위 순으로 돌려준다.
 * 연결 끊김 > 구역 이탈 > 내 위치 오류 > 오프라인(이전 정보) > 호송·준비 안내.
 * 화면은 첫 번째만 알림 칸에 보이고, 나머지는 "+N" 으로 접는다.
 */
fun GameMapUiState.alerts(role: PlayerRole, showReconnected: Boolean = false): List<MapAlert> = buildList {
    if (showReconnected) add(MapAlert(MapAlertKind.RECONNECTED, "다시 연결되었습니다 · 최신 경기 정보로 바꿨습니다", AppColors.Success))
    if (connectionWarningRemainingMillis != null) {
        add(MapAlert(MapAlertKind.CONNECTION_LOST, "서버와 연결이 끊어졌습니다", AppColors.Error))
    }
    if (isOutOfZone) {
        add(MapAlert(MapAlertKind.OUT_OF_ZONE, "⚠ 게임 구역 밖입니다. 바로 돌아오세요.", AppColors.Error))
    }
    myLocationError?.let { add(MapAlert(MapAlertKind.MY_LOCATION_ERROR, "내 위치 오류: $it", AppColors.Error)) }
    if (isLocationStale || othersError != null) {
        val checkedAt = othersReceivedAtEpochMillis?.let { " · 마지막 위치 확인: ${formatClockTime(it)}" }.orEmpty()
        add(MapAlert(MapAlertKind.OFFLINE_OR_STALE, "오프라인 · 이전 정보 기준$checkedAt", AppColors.Jail))
    }
    val game = game ?: return@buildList
    if (game.status == GameStatus.READY) {
        val untilStart = (game.startsAtEpochMillis ?: nowEpochMillis) - nowEpochMillis
        add(MapAlert(MapAlertKind.NOTICE, "준비 중 · 경기 시작까지 ${formatRemaining(untilStart)}", AppColors.Jail))
    }
    if (role == PlayerRole.POLICE) {
        escortedThief?.let { add(MapAlert(MapAlertKind.NOTICE, "호송 중: ${it.nickname} — 감옥까지 함께 이동하세요", AppColors.Jail)) }
    } else if (me?.status == PlayerStatus.ESCORTED) {
        add(MapAlert(MapAlertKind.NOTICE, "체포됨 · 경찰과 함께 감옥으로 이동 중입니다. 호송 중에는 구출될 수 없습니다.", AppColors.Jail))
    }
    game.activeMission?.let { mission ->
        val left = formatRemaining(mission.deadlineAtEpochMillis - nowEpochMillis)
        add(MapAlert(MapAlertKind.NOTICE, "미션: 초록 원 안으로 이동 · 남은 시간 $left", AppColors.Success))
    }
}
