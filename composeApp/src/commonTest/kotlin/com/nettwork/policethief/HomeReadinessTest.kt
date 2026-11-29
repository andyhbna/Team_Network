package com.nettwork.policethief

import com.nettwork.policethief.presentation.home.HomeUiState
import com.nettwork.policethief.presentation.home.ServerUiState
import kotlin.test.Test
import kotlin.test.assertFalse

class HomeReadinessTest {
    @Test
    fun retryingOfflineServer_keepsMatchingLocked() {
        val state = HomeUiState(server = ServerUiState.Offline("서버에 연결하지 못했습니다", retrying = true))
        assertFalse(state.canStartMatching)
    }
}
