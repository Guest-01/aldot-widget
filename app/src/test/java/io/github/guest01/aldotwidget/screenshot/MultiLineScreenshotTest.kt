package io.github.guest01.aldotwidget.screenshot

import io.github.guest01.aldotwidget.data.Line
import io.github.guest01.aldotwidget.data.Quota
import io.github.guest01.aldotwidget.data.sampleSnapshot
import io.github.guest01.aldotwidget.ui.MainUiState
import io.github.guest01.aldotwidget.ui.lines.LinePickerMode
import io.github.guest01.aldotwidget.ui.lines.LinePickerScreen
import io.github.guest01.aldotwidget.ui.main.HomeScreen
import org.junit.Test

/** 다회선(1.1.0, 이슈 #3) 화면: 홈 회선 칩, 볼 수 없는 회선 안내, 위젯 회선 고르기. 시안 "다회선 (1.1.0)"과 비교한다 */
class MultiLineScreenshotTest : ScreenshotTest() {

    private val lines = listOf(
        Line("A", "XA", "010-12**-34**", "알뜰폰", "5G 데이터 15GB+", representative = true),
        Line("B", "XB", "010-55**-12**", "헬로모바일", "[헬로모바일] LTE 데이터 15GB"),
        Line("C", "XC", "010-77**-90**", "스마텔", "[스마텔] LTE 유심 7GB", queryable = false),
        Line("D", "XD", "010-33**-56**", "티플러스", "[티플러스] 청소년 선불 2GB", prepaid = true, child = true),
    )
    private val base = sampleSnapshot()
    private val snapshots = mapOf(
        "A" to base,
        "B" to base.copy(phoneMasked = "010-55**-12**", partnerName = "헬로모바일", planName = "[헬로모바일] LTE 데이터 15GB", data = Quota(15L * 1024 * 1024, 6L * 1024 * 1024)),
        "D" to base.copy(phoneMasked = "010-33**-56**", partnerName = "티플러스", planName = "[티플러스] 청소년 선불 2GB", data = Quota(2L * 1024 * 1024, 1536L * 1024)),
    )

    private fun ready(selected: String) = MainUiState.Ready(
        snapshot = snapshots[selected] ?: base,
        lines = lines,
        snapshots = snapshots,
        selectedLine = lines.first { it.entrId == selected },
        lineUnavailable = selected !in snapshots,
    )

    private fun home(selected: String, dark: Boolean = false) = show(dark) {
        HomeScreen(ready(selected), showBatteryWarning = false, onFixBattery = {}, onRefresh = {}, onAddWidget = {}, onOpenSettings = {})
    }

    @Test fun homeRepresentative() { home("A"); shot("multiline_home_rep") }

    @Test fun homeOther() { home("B"); shot("multiline_home_other") }

    @Test fun homeUnavailable() { home("C"); shot("multiline_home_unavailable") }

    @Test fun homePrepaidDark() { home("D", dark = true); shot("multiline_home_prepaid_dark") }

    private fun picker(mode: LinePickerMode, initial: String, dark: Boolean = false) = show(dark) {
        LinePickerScreen(lines, snapshots, initial, mode, onConfirm = {}, onClose = {})
    }

    @Test fun pickerPlace() { picker(LinePickerMode.PLACE, "A"); shot("multiline_picker_place") }

    @Test fun pickerApp() { picker(LinePickerMode.APP, "B"); shot("multiline_picker_app") }

    @Test fun pickerChangeDark() { picker(LinePickerMode.CHANGE, "D", dark = true); shot("multiline_picker_change_dark") }
}
