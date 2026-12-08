package io.github.guest01.aldotwidget.ui

import io.github.guest01.aldotwidget.data.Line
import io.github.guest01.aldotwidget.data.Quota
import io.github.guest01.aldotwidget.data.SyncStatus
import io.github.guest01.aldotwidget.data.UsageSnapshot
import io.github.guest01.aldotwidget.data.UsageState
import io.github.guest01.aldotwidget.data.UsageStateJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class UiStateTest {

    private val snapshot = UsageSnapshot(
        phoneMasked = "010-12**-34**", partnerName = "티플러스", planName = "요금제",
        periodStart = "2026.10.01", periodEnd = "2026.10.28", remainDays = 3,
        data = Quota(3044253, 2192504), voice = Quota(3484, 297), sms = Quota(59, 0),
        fetchedAt = Instant.ofEpochMilli(1_793_000_000_000),
    )

    @Test
    fun `로그인 직후 첫 조회 중이면 로딩`() {
        assertEquals(MainUiState.Loading, toUiState(UsageState(), refreshing = true))
    }

    @Test
    fun `한 번도 조회한 적이 없으면 바로 로그인(첫 실행) 화면`() {
        assertEquals(MainUiState.NeedLogin, toUiState(UsageState(), refreshing = false))
    }

    @Test
    fun `저장된 값이 있으면 새로고침 중에도 바로 보여 준다`() {
        val ui = toUiState(UsageState(snapshot, SyncStatus.OK), refreshing = true)
        assertEquals(MainUiState.Ready(snapshot, refreshing = true), ui)
    }

    @Test
    fun `갱신이 실패해도 이전 값과 오류를 함께 보여 준다`() {
        val ui = toUiState(UsageState(snapshot, SyncStatus.ERROR, "timeout"), refreshing = false)
        assertEquals(MainUiState.Ready(snapshot, error = "timeout"), ui)
    }

    @Test
    fun `저장된 값 없이 실패하면 오류 화면`() {
        val ui = toUiState(UsageState(status = SyncStatus.ERROR, errorMessage = "timeout"), refreshing = false)
        assertEquals(MainUiState.Failed("timeout"), ui)
    }

    @Test
    fun `로그인이 필요하면 로그인 화면, 로그인 직후 조회 중이면 로딩`() {
        val needLogin = UsageState(snapshot, SyncStatus.NEED_LOGIN)
        assertEquals(MainUiState.NeedLogin, toUiState(needLogin, refreshing = false))
        assertEquals(MainUiState.Loading, toUiState(needLogin, refreshing = true))
    }

    private val rep = Line("A", "XA", "010-12**-34**", representative = true)
    private val other = Line("B", "XB", "010-55**-12**")
    private val hidden = Line("C", "XC", "010-77**-90**", queryable = false)
    private val multi = UsageState(
        snapshot = snapshot, status = SyncStatus.OK,
        lines = listOf(rep, other, hidden),
        snapshots = mapOf("A" to snapshot, "B" to snapshot.copy(planName = "다른 요금제")),
    )

    @Test
    fun `여러 회선, 고른 회선이 없으면 대표회선, 고르면 그 회선`() {
        val first = toUiState(multi, refreshing = false) as MainUiState.Ready
        assertEquals(rep, first.selectedLine)
        assertEquals("요금제", first.snapshot.planName)
        assertEquals(3, first.lines.size)

        val picked = toUiState(multi, refreshing = false, homeLineId = "B") as MainUiState.Ready
        assertEquals(other, picked.selectedLine)
        assertEquals("다른 요금제", picked.snapshot.planName)
        assertFalse(picked.lineUnavailable)
    }

    @Test
    fun `여러 회선, 볼 수 없는 회선을 고르면 안내, 목록에 없는 회선이면 대표회선`() {
        val hiddenUi = toUiState(multi, refreshing = false, homeLineId = "C") as MainUiState.Ready
        assertEquals(hidden, hiddenUi.selectedLine)
        assertTrue(hiddenUi.lineUnavailable)

        val gone = toUiState(multi, refreshing = false, homeLineId = "Z") as MainUiState.Ready
        assertEquals(rep, gone.selectedLine)
    }

    @Test
    fun `저장 형식(JSON)으로 바꿨다가 되돌려도 같은 값`() {
        val state = UsageState(snapshot, SyncStatus.ERROR, "timeout")
        val json = UsageStateJson.encode(state)
        assertTrue(json.contains("\"fetchedAt\":1793000000000"))
        assertEquals(state, UsageStateJson.decode(json))
    }
}
