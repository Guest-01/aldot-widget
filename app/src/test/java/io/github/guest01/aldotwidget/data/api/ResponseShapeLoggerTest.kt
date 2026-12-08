package io.github.guest01.aldotwidget.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ResponseShapeLoggerTest {

    private fun shape(json: String) = ResponseShapeLogger.shapeOf(AldotJson.parseToJsonElement(json))

    @Test
    fun `전화번호와 ID는 길이만 남기고 플래그와 결과 코드는 그대로 남긴다`() {
        val result = shape(
            """{"resultCode":"0000","entrSvcList":[
                {"entrId":"500012345678","encnTlno":"010-12**-34**","ptnSlcrOfrYn":"Y","childYn":"N"},
                {"entrId":"500087654321","encnTlno":"010-98**-76**","ptnSlcrOfrYn":"N","extra":null}
            ],"erpEntrSvcInfo":{"entrId":"500012345678"}}"""
        )
        assertEquals(
            "{resultCode: \"0000\", entrSvcList: [2]" +
                "({entrId: str(12), encnTlno: str(13), ptnSlcrOfrYn: \"Y\", childYn: \"N\"}, " +
                "{entrId: str(12), encnTlno: str(13), ptnSlcrOfrYn: \"N\", extra: null}), " +
                "erpEntrSvcInfo: {entrId: str(12)}}",
            result,
        )
        assertFalse(result.contains("5000"))
        assertFalse(result.contains("010-"))
    }

    @Test
    fun `숫자와 불리언과 빈 배열`() {
        assertEquals("{remainDay: num, qos: true, useRingList: [0]()}", shape("""{"remainDay":5,"qos":true,"useRingList":[]}"""))
    }
}
