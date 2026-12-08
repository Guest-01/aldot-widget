package io.github.guest01.aldotwidget.data.api

import android.content.Context
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * 개발용 앱에서만 붙이는 "가짜 다회선" 인터셉터. 회선이 하나뿐인 계정으로 다회선 화면을 만들고 시험하려고 쓴다.
 * DemoReceiver의 state=lines / lines-off로 켜고 끈다 (앱을 다시 시작해도 유지).
 *
 * - lineInfo: 실제 회선(대표회선)에 가짜 회선 3개를 끼워 넣는다. 가짜 하나를 목록 맨 앞에 두어
 *   "목록의 첫 번째 = 대표회선"이라고 가정한 코드를 잡아낸다 (대표회선은 erpEntrSvcInfo로 알아야 한다).
 * - real-time: 가짜 회선 요청은 실제 회선으로 바꿔 보내고, 응답의 데이터 값만 회선마다 다르게 바꾼다.
 */
class FakeLinesInterceptor(context: Context) : Interceptor {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 마지막 lineInfo 응답에서 본 실제 회선 (가짜 회선의 real-time 요청을 이 회선으로 돌린다) */
    @Volatile private var realLine: Pair<String, String>? = null

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!prefs.getBoolean(KEY_ON, false)) return chain.proceed(request)
        return when (request.url.encodedPath) {
            AldotApi.LINE_INFO_PATH -> {
                val response = chain.proceed(request)
                if (!response.isSuccessful) return response
                val (body, real) = FakeLines.rewriteLineInfo(response.body.string())
                if (real != null) realLine = real
                response.newBuilder().body(body.toResponseBody(JSON)).build()
            }
            AldotApi.REAL_TIME_PATH -> {
                val entrId = request.url.queryParameter("entrId").orEmpty()
                val fake = FakeLines.byId(entrId) ?: return chain.proceed(request)
                val real = realLine
                if (fake.notProvided || real == null) {
                    // 사이트는 정보 미제공 회선을 조회하지 않는다. 실수로 조회하면 서버가 어떻게 답할지 몰라 오류로 흉내 낸다
                    return response(chain, 200, """{"resultCode":"9999","resultMsg":"가짜 회선: 조회할 수 없는 회선"}""")
                }
                val url = request.url.newBuilder()
                    .setQueryParameter("entrId", real.first)
                    .setQueryParameter("xUserId", real.second)
                    .build()
                val response = chain.proceed(request.newBuilder().url(url).build())
                if (!response.isSuccessful) return response
                val body = FakeLines.rewriteRealTime(response.body.string(), fake)
                response.newBuilder().body(body.toResponseBody(JSON)).build()
            }
            else -> chain.proceed(request)
        }
    }

    private fun response(chain: Interceptor.Chain, code: Int, body: String) = Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(code)
        .message("fake")
        .body(body.toResponseBody(JSON))
        .build()

    companion object {
        private const val PREFS = "debug_fake_lines"
        private const val KEY_ON = "on"
        private val JSON = "application/json".toMediaType()

        fun setEnabled(context: Context, on: Boolean) {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putBoolean(KEY_ON, on).apply()
        }
    }
}

/** 가짜 회선 정의와 응답 고치기. 안드로이드에 의존하지 않아 단위 테스트한다. */
object FakeLines {

    data class Fake(
        val entrId: String,
        val xuserId: String,
        val masked: String,
        val partner: String,
        val plan: String,
        /** ptnSlcrOfrYn = "N": 파트너사가 정보를 주지 않는 회선 */
        val notProvided: Boolean = false,
        val prepaid: Boolean = false,
        val child: Boolean = false,
        /** 데이터 제공량·사용량 (KB). null이면 실제 응답 그대로 */
        val dataKb: Pair<Long, Long>? = null,
        /** 기본 데이터와 같은 크기의 "테더링 데이터" 항목을 하나 더 붙인다 (앱은 합산에서 빼야 한다) */
        val tethering: Boolean = false,
    )

    private const val GB = 1024L * 1024

    /** 목록 순서: [일반, 실제(대표), 정보 미제공, 선불·자녀] */
    val all = listOf(
        Fake("FAKE00000001", "FAKEX00001", "010-55**-12**", "헬로모바일", "[헬로모바일] LTE 데이터 15GB",
            dataKb = 15 * GB to 6 * GB + 300 * 1024, tethering = true),
        Fake("FAKE00000002", "FAKEX00002", "010-77**-34**", "가상통신", "[가상통신] 정보 미제공 요금제",
            notProvided = true),
        Fake("FAKE00000003", "FAKEX00003", "010-33**-56**", "티플러스", "[티플러스] 선불 자녀 데이터 2GB",
            prepaid = true, child = true, dataKb = 2 * GB to 1536L * 1024),
    )

    fun byId(entrId: String): Fake? = all.firstOrNull { it.entrId == entrId }

    /**
     * lineInfo 응답에 가짜 회선을 끼워 넣는다.
     * @return 고친 본문과, 실제 회선의 (entrId, xuserId). 실제 회선을 못 찾으면 본문을 그대로 돌려준다.
     */
    fun rewriteLineInfo(body: String): Pair<String, Pair<String, String>?> {
        val root = AldotJson.parseToJsonElement(body).jsonObject
        val list = root["entrSvcList"] as? JsonArray ?: return body to null
        val real = list.firstOrNull()?.jsonObject ?: return body to null
        val realId = real.string("entrId") ?: return body to null
        val realX = real.string("xuserId") ?: return body to null
        val fakes = all.map { fakeLine(real, it) }
        val lines = JsonArray(listOf(fakes[0], real, fakes[1], fakes[2]))
        val rewritten = JsonObject(root + ("entrSvcList" to lines))
        return rewritten.toString() to (realId to realX)
    }

    /**
     * 실제 회선 응답을 바탕으로 데이터 값만 바꾼다.
     * 선불 회선은 실제 서버처럼 바이트 단위로 보내고, [Fake.tethering]이면 테더링 항목을 덧붙인다.
     */
    fun rewriteRealTime(body: String, fake: Fake): String {
        val (totalKb, usedKb) = fake.dataKb ?: return body
        val unit = if (fake.prepaid) 1024 else 1
        val root = AldotJson.parseToJsonElement(body).jsonObject
        val item = (root["useDataList"] as? JsonArray)?.firstOrNull()?.jsonObject ?: return body
        val main = JsonObject(
            item + mapOf(
                "alloValue" to JsonPrimitive((totalKb * unit).toString()),
                "useValue" to JsonPrimitive((usedKb * unit).toString()),
            ),
        )
        val tethering = JsonObject(
            item + mapOf(
                "order" to JsonPrimitive((item["order"]?.toString()?.toIntOrNull() ?: 1) + 1),
                "itemName" to JsonPrimitive("테더링 데이터"),
                "alloValue" to JsonPrimitive((totalKb * unit).toString()),
                "useValue" to JsonPrimitive((usedKb / 3 * unit).toString()),
            ),
        )
        val items = if (fake.tethering) listOf(main, tethering) else listOf(main)
        return JsonObject(root + ("useDataList" to JsonArray(items))).toString()
    }

    private fun fakeLine(real: JsonObject, fake: Fake): JsonObject = buildJsonObject {
        real.forEach { (key, value) -> put(key, value) }
        put("entrId", JsonPrimitive(fake.entrId))
        put("xuserId", JsonPrimitive(fake.xuserId))
        put("encnTlno", JsonPrimitive(fake.masked))
        // 실제 회선의 마스킹 없는 번호가 가짜 회선에 따라가지 않게 지운다
        put("encnTlnoUnMask", JsonPrimitive(""))
        put("mvnopPtnNm", JsonPrimitive(fake.partner))
        put("ppNm", JsonPrimitive(fake.plan))
        put("ptnSlcrOfrYn", JsonPrimitive(if (fake.notProvided) "N" else "Y"))
        put("ppayAcntYn", JsonPrimitive(if (fake.prepaid) "Y" else "N"))
        put("childYn", JsonPrimitive(if (fake.child) "Y" else "N"))
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
