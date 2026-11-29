package com.nettwork.policethief

import com.nettwork.policethief.domain.model.Game
import com.nettwork.policethief.domain.model.GamePlayer
import com.nettwork.policethief.presentation.game.GameMapUiState
import com.nettwork.policethief.presentation.game.MapAlertKind
import com.nettwork.policethief.presentation.game.alerts
import com.nettwork.policethief.shared.model.GameStatus
import com.nettwork.policethief.shared.model.PlayerConnectionState
import com.nettwork.policethief.shared.model.PlayerRole
import com.nettwork.policethief.shared.model.PlayerStatus
import com.nettwork.policethief.shared.rules.GameRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapAlertsTest {
    private val lostAt = 1_000_000L

    private fun me(outOfZone: Boolean) = GamePlayer(
        "me", "me", PlayerRole.POLICE, PlayerStatus.ACTIVE, null, 0, PlayerConnectionState.CONNECTED,
        outOfZoneSinceEpochMillis = if (outOfZone) lostAt else null,
    )

    private fun game(status: GameStatus, player: GamePlayer) = Game(
        gameId = "g", status = status, centerLatitude = 37.0, centerLongitude = 127.0, currentRadiusMeters = 500.0, jailRadiusMeters = 10.0,
        startsAtEpochMillis = lostAt + 60_000, endsAtEpochMillis = lostAt + 1_800_000, endedAtEpochMillis = null, result = null,
        endReason = null, players = listOf(player),
    )

    /** 모든 종류의 문제가 한꺼번에 있는 상태: 연결 끊김, 구역 이탈, 내 위치 오류, 오래된 정보, 준비 안내. */
    private fun everythingWrong(connectionLost: Boolean = true): GameMapUiState {
        val player = me(outOfZone = true)
        return GameMapUiState(
            game = game(GameStatus.READY, player),
            me = player,
            myLocationError = "GPS 신호 없음",
            othersError = "서버 응답 없음",
            nowEpochMillis = lostAt,
            deviceNowEpochMillis = lostAt + 10_000,
            connectionLostSinceEpochMillis = if (connectionLost) lostAt else null,
        )
    }

    @Test
    fun alerts_areOrderedByPriority_connectionLostFirst() {
        val kinds = everythingWrong().alerts(PlayerRole.POLICE).map { it.kind }
        assertEquals(
            listOf(
                MapAlertKind.CONNECTION_LOST,
                MapAlertKind.OUT_OF_ZONE,
                MapAlertKind.MY_LOCATION_ERROR,
                MapAlertKind.OFFLINE_OR_STALE,
                MapAlertKind.NOTICE,
            ),
            kinds,
        )
    }

    @Test
    fun withoutConnectionLoss_outOfZoneIsTheTopAlert_andOthersAreCounted() {
        val alerts = everythingWrong(connectionLost = false).alerts(PlayerRole.POLICE)
        assertEquals(MapAlertKind.OUT_OF_ZONE, alerts.first().kind)
        assertEquals(3, alerts.size - 1)
    }

    @Test
    fun reconnectedNotice_comesFirst_onlyWhileRequested() {
        val state = everythingWrong(connectionLost = false)
        assertEquals(MapAlertKind.RECONNECTED, state.alerts(PlayerRole.POLICE, showReconnected = true).first().kind)
        assertTrue(state.alerts(PlayerRole.POLICE).none { it.kind == MapAlertKind.RECONNECTED })
    }

    @Test
    fun connectionLossIsIgnoredBeforeDebounce_andNoAlertsWhenHealthy() {
        val brief = GameMapUiState(connectionLostSinceEpochMillis = lostAt, deviceNowEpochMillis = lostAt + 1_000)
        assertTrue(brief.alerts(PlayerRole.THIEF).isEmpty())
        assertEquals(GameRules.RECONNECT_GRACE_MILLIS - 10_000, everythingWrong().connectionWarningRemainingMillis)
    }
}
