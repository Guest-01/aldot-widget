package io.github.guest01.aldotwidget.data

import io.github.guest01.aldotwidget.data.api.AldotJson
import io.github.guest01.aldotwidget.data.api.RealTimeResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.Instant

class UsageMappingTest {

    // 2026-10-26 실제 응답에서 식별값만 지운 예시
    private val sample = """
        {"resultCode":"0000","resultMsg":"정상 처리되었습니다.","esimYn":null,
         "firstDay":"2026.10.01","lastDay":"2026.10.26","remainDay":5,
         "useDataList":[{"order":1,"svcTypCd":"PT","svcUnitCd":"U","alloValue":"3044253","useValue":"2192504","itemName":"월 기본 제공 데이터","qos":false}],
         "useVoicList":[{"order":2,"svcTypCd":"VM","svcUnitCd":"M","alloValue":"3484","useValue":"297","itemName":"음성통화"}],
         "useSmsList":[{"order":0,"svcTypCd":"SS","svcUnitCd":"O","alloValue":"59","useValue":"0","itemName":"문자"}],
         "useRingList":null,"overDataValue":null}
    """.trimIndent()

    private val line = Line(entrId = "1", xuserId = "2", phoneMasked = "010-12**-34**", partnerName = "티플러스", planName = "요금제")

    @Test
    fun `실제 응답을 스냅샷으로 바꾼다`() {
        val snapshot = AldotJson.decodeFromString<RealTimeResponse>(sample)
            .toSnapshot(line, Instant.EPOCH)

        assertEquals(Quota(total = 3044253, used = 2192504), snapshot.data)
        assertEquals(Quota(total = 3484, used = 297), snapshot.voice)
        assertEquals(Quota(total = 59, used = 0), snapshot.sms)
        assertEquals(5, snapshot.remainDays)
        assertEquals("2026.10.01", snapshot.periodStart)
    }

    @Test
    fun `여러 항목은 합산하고 숫자가 아닌 항목은 건너뛴다`() {
        val json = """
            {"useDataList":[
              {"alloValue":"1000","useValue":"100"},
              {"alloValue":"500","useValue":"50"},
              {"alloValue":"무제한","useValue":"1"}
            ]}
        """.trimIndent()
        val snapshot = AldotJson.decodeFromString<RealTimeResponse>(json).toSnapshot(line, Instant.EPOCH)

        assertEquals(Quota(total = 1500, used = 150), snapshot.data)
        assertNull(snapshot.voice)
    }

    @Test
    fun `테더링·핫스팟·QoS 항목은 남은 데이터에 더하지 않는다`() {
        val json = """
            {"useDataList":[
              {"order":3,"itemName":"핫스팟 제공량","alloValue":"300","useValue":"30"},
              {"order":1,"itemName":"월 기본 제공 데이터","alloValue":"1000","useValue":"100"},
              {"order":2,"itemName":"테더링 데이터","alloValue":"1000","useValue":"40"},
              {"order":4,"itemName":"이월 데이터","alloValue":"500","useValue":"50"},
              {"order":5,"itemName":"QoS","alloValue":"9999","useValue":"0"},
              {"order":6,"itemName":"Hot Spot 테 더 링","alloValue":"10","useValue":"1"}
            ]}
        """.trimIndent()
        val snapshot = AldotJson.decodeFromString<RealTimeResponse>(json).toSnapshot(line, Instant.EPOCH)

        // 기본 1000 + 이월 500만 남는다
        assertEquals(Quota(total = 1500, used = 150), snapshot.data)
    }

    @Test
    fun `맨 앞 항목은 이름에 테더링이 있어도 빼지 않는다`() {
        val json = """
            {"useDataList":[
              {"order":2,"itemName":"테더링","alloValue":"200","useValue":"20"},
              {"order":1,"itemName":"기본 데이터(테더링 포함)","alloValue":"1000","useValue":"100"}
            ]}
        """.trimIndent()
        val snapshot = AldotJson.decodeFromString<RealTimeResponse>(json).toSnapshot(line, Instant.EPOCH)

        assertEquals(Quota(total = 1000, used = 100), snapshot.data)
    }

    @Test
    fun `선불 회선의 데이터는 바이트라서 KB로 바꾼다`() {
        val json = """{"useDataList":[{"order":1,"alloValue":"2147483648","useValue":"1073741824"}],
            "useVoicList":[{"alloValue":"600","useValue":"60"}]}"""
        val snapshot = AldotJson.decodeFromString<RealTimeResponse>(json)
            .toSnapshot(line.copy(prepaid = true), Instant.EPOCH)

        assertEquals(Quota(total = 2L * 1024 * 1024, used = 1024L * 1024), snapshot.data)
        assertEquals("2.0 GB", UsageFormat.dataKb(snapshot.data!!.total))
        // 음성·문자는 단위가 같다
        assertEquals(Quota(total = 600, used = 60), snapshot.voice)
    }

    @Test
    fun `사이트와 같은 표기로 바꾼다`() {
        assertEquals("2.9 GB", UsageFormat.dataKb(3044253))
        assertEquals("2.1 GB", UsageFormat.dataKb(2192504))
        // MB는 정수로, 반올림하지 않고 버린다 (831.8 → 831, 1023.9 → 1023)
        assertEquals("831 MB", UsageFormat.dataKb(3044253 - 2192504))
        assertEquals("1023 MB", UsageFormat.dataKb(1024L * 1024 - 100))
        assertEquals("1.0 GB", UsageFormat.dataKb(1024L * 1024))
        assertEquals("100.7 GB", UsageFormat.dataKb((100.7 * 1024 * 1024).toLong() + 1))
        assertEquals("58분", UsageFormat.voiceMinutes(3484))
        assertEquals("4분", UsageFormat.voiceMinutes(297))
        assertEquals("5분", UsageFormat.voiceMinutes(300))
        assertEquals("0분", UsageFormat.voiceMinutes(7))
        assertEquals("59건", UsageFormat.smsCount(59))
    }
}
