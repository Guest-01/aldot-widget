package io.github.guest01.aldotwidget.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class FakeLinesTest {

    private val realLineInfo = """{"resultCode":"0000","entrSvcList":[
        {"entrId":"500012345678","xuserId":"X123456789","encnTlno":"010-12**-34**","encnTlnoUnMask":"01012345678",
         "mvnopPtnNm":"티플러스","ppNm":"[티플러스] 실제","ptnSlcrOfrYn":"Y","ppayAcntYn":"N","childYn":null}
    ],"erpEntrSvcInfo":{"entrId":"500012345678"}}"""

    @Test
    fun `실제 회선 앞뒤로 가짜 회선을 끼우고 대표회선 정보는 그대로 둔다`() {
        val (body, real) = FakeLines.rewriteLineInfo(realLineInfo)
        assertEquals("500012345678" to "X123456789", real)

        val parsed = AldotJson.decodeFromString(LineInfoResponse.serializer(), body)
        val ids = parsed.entrSvcList!!.map { it.entrId }
        assertEquals(listOf("FAKE00000001", "500012345678", "FAKE00000002", "FAKE00000003"), ids)
        // 대표회선은 목록의 첫 번째가 아니다
        assert(body.contains(""""erpEntrSvcInfo":{"entrId":"500012345678"}"""))
        // 마스킹 없는 실제 번호는 실제 회선 항목에만 있다
        assertEquals(1, Regex("01012345678").findAll(body).count())
    }

    @Test
    fun `가짜 회선의 플래그`() {
        val (body, _) = FakeLines.rewriteLineInfo(realLineInfo)
        assert(body.contains(""""entrId":"FAKE00000002"""") )
        val fake2 = Regex("""\{[^{}]*"entrId":"FAKE00000002"[^{}]*\}""").find(body)!!.value
        assert(fake2.contains(""""ptnSlcrOfrYn":"N""""))
        val fake3 = Regex("""\{[^{}]*"entrId":"FAKE00000003"[^{}]*\}""").find(body)!!.value
        assert(fake3.contains(""""ppayAcntYn":"Y"""") && fake3.contains(""""childYn":"Y""""))
    }

    @Test
    fun `회선 목록이 없으면 그대로 돌려준다`() {
        val body = """{"resultCode":"0000","entrSvcList":[]}"""
        val (result, real) = FakeLines.rewriteLineInfo(body)
        assertEquals(body, result)
        assertNull(real)
    }

    @Test
    fun `사용량은 데이터 값만 회선마다 바꾼다`() {
        val realTime = """{"resultCode":"0000","remainDay":5,
            "useDataList":[{"itemName":"월 기본","alloValue":"3044253","useValue":"2192504"}],
            "useVoicList":[{"alloValue":"3484","useValue":"297"}]}"""
        val fake = FakeLines.byId("FAKE00000001")!!
        val parsed = AldotJson.decodeFromString(RealTimeResponse.serializer(), FakeLines.rewriteRealTime(realTime, fake))
        val (data, tethering) = parsed.useDataList!!
        assertEquals(fake.dataKb!!.first.toString(), data.alloValue)
        assertEquals(fake.dataKb!!.second.toString(), data.useValue)
        assertEquals("월 기본", data.itemName)
        // 첫 번째 가짜 회선에는 테더링 항목이 덧붙는다
        assertEquals("테더링 데이터", tethering.itemName)
        assertEquals("3484", parsed.useVoicList!!.single().alloValue)
        assertEquals(5, parsed.remainDay)
    }

    @Test
    fun `선불 가짜 회선은 데이터를 바이트로 보낸다`() {
        val realTime = """{"useDataList":[{"itemName":"월 기본","alloValue":"1","useValue":"0"}]}"""
        val fake = FakeLines.byId("FAKE00000003")!!
        val parsed = AldotJson.decodeFromString(RealTimeResponse.serializer(), FakeLines.rewriteRealTime(realTime, fake))
        assertEquals((fake.dataKb!!.first * 1024).toString(), parsed.useDataList!!.single().alloValue)
    }

    @Test
    fun `가짜가 아닌 회선 ID는 찾지 않는다`() {
        assertNull(FakeLines.byId("500012345678"))
        assertFalse(FakeLines.all.any { it.entrId.isBlank() })
    }
}
