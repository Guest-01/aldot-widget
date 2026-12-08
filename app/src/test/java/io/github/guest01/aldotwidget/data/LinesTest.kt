package io.github.guest01.aldotwidget.data

import io.github.guest01.aldotwidget.data.api.AldotJson
import io.github.guest01.aldotwidget.data.api.LineInfoResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class LinesTest {

    private fun line(id: String, phone: String?, rep: Boolean = false, queryable: Boolean = true) =
        Line(entrId = id, xuserId = "X$id", phoneMasked = phone, representative = rep, queryable = queryable)

    private fun snapshot(plan: String) = sampleSnapshot(Instant.EPOCH).copy(planName = plan)

    @Test
    fun `대표회선 표시가 없으면 첫 회선이 대표`() {
        val lines = AldotJson.decodeFromString(
            LineInfoResponse.serializer(),
            """{"entrSvcList":[{"entrId":"A","xuserId":"1"},{"entrId":"B","xuserId":"2","ppayAcntYn":"Y","childYn":"Y"}]}""",
        ).toLines()
        assertEquals(listOf(true, false), lines.map { it.representative })
        assertTrue(lines[1].prepaid && lines[1].child)
        assertTrue(lines.all { it.queryable })
    }

    @Test
    fun `대표회선 표시가 목록에 없는 회선을 가리키면 첫 회선`() {
        val lines = AldotJson.decodeFromString(
            LineInfoResponse.serializer(),
            """{"entrSvcList":[{"entrId":"A","xuserId":"1"},{"entrId":"B","xuserId":"2"}],"erpEntrSvcInfo":{"entrId":"Z"}}""",
        ).toLines()
        assertEquals("A", lines.first { it.representative }.entrId)
    }

    @Test
    fun `칩은 가운데·끝 자리`() {
        assertEquals("12**-34**", LineLabels.chip(line("A", "010-12**-34**")))
        assertEquals("회선", LineLabels.chip(line("A", null)))
    }

    @Test
    fun `위젯 끝자리, 회선이 하나면 붙이지 않고, 끝자리가 겹치면 가운데 자리까지`() {
        val a = line("A", "010-12**-34**", rep = true)
        val b = line("B", "010-55**-12**")
        val c = line("C", "010-56**-34**")
        assertNull(LineLabels.widgetTag(a, listOf(a)))
        assertEquals("34**", LineLabels.widgetTag(a, listOf(a, b)))
        assertEquals("12**-34**", LineLabels.widgetTag(a, listOf(a, b, c)))
        assertEquals("12**", LineLabels.widgetTag(b, listOf(a, b, c)))
    }

    @Test
    fun `1점0 버전에서 저장한 상태(회선 목록 없음)도 대표회선 값으로 읽힌다`() {
        val old = UsageState(snapshot = snapshot("옛 요금제"), status = SyncStatus.OK)
        val json = UsageStateJson.encode(old).replace(Regex(""","lines":\[[^]]*]"""), "").replace(Regex(""","snapshots":\{[^}]*}"""), "")
        val decoded = UsageStateJson.decode(json)
        assertFalse(decoded.multiLine)
        assertEquals("옛 요금제", decoded.snapshotFor(null)?.planName)
    }

    @Test
    fun `조회 결과 합치기, 못 받은 회선은 이전 값, 사라지거나 볼 수 없게 된 회선은 지운다`() {
        val before = UsageState(
            lines = listOf(line("A", "010-1-1", rep = true), line("B", "010-2-2"), line("C", "010-3-3")),
            snapshots = mapOf("A" to snapshot("a0"), "B" to snapshot("b0"), "C" to snapshot("c0")),
        )
        val account = AccountUsage(
            lines = listOf(line("A", "010-1-1", rep = true), line("B", "010-2-2", queryable = false), line("D", "010-4-4")),
            snapshots = mapOf("A" to snapshot("a1")),
        )
        val after = before.withAccount(account)
        assertEquals(mapOf("A" to "a1"), after.snapshots.mapValues { it.value.planName })
        assertEquals("a1", after.snapshot?.planName)
        assertEquals("a1", after.snapshotFor(null)?.planName)

        // D는 이번에 못 받았지만 다음에는 이전 값이 남는다
        val next = after.withAccount(account.copy(snapshots = mapOf("A" to snapshot("a2"), "D" to snapshot("d1"))))
            .withAccount(account.copy(snapshots = mapOf("A" to snapshot("a3"))))
        assertEquals("d1", next.snapshotFor("D")?.planName)
    }
}
