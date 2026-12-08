package io.github.guest01.aldotwidget.data.api

import android.util.Log
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.Response

/**
 * 개발용 앱에서만 붙이는 인터셉터. 지정한 API 응답의 "구조"만 logcat에 남긴다.
 * 키 이름, 값의 종류, 목록 길이만 보이고 전화번호·ID 같은 값은 남기지 않는다.
 * 실제 계정에서 서버가 어떤 필드를 보내는지 확인할 때 쓴다 (예: 다회선 관련 필드).
 */
class ResponseShapeLogger(private val paths: Set<String>) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val path = chain.request().url.encodedPath
        if (path in paths) {
            runCatching {
                val body = response.peekBody(MAX_PEEK_BYTES).string()
                Log.d(TAG, "$path ${shapeOf(AldotJson.parseToJsonElement(body))}")
            }.onFailure { Log.d(TAG, "$path (shape unavailable: ${it.javaClass.simpleName})") }
        }
        return response
    }

    companion object {
        private const val TAG = "ApiShape"
        private const val MAX_PEEK_BYTES = 256L * 1024

        /**
         * JSON 값을 값 없이 구조로만 바꾼다.
         * - 객체: {키: 구조, ...}
         * - 배열: [길이] 뒤에 항목마다의 구조 (항목마다 필드가 다를 수 있어서 전부 보인다)
         * - 문자열: "Y", "N", "" 같은 한 글자 이하 플래그와 결과 코드만 그대로, 나머지는 str(길이)
         * - 숫자: num, 불리언: 값 그대로, null: null
         */
        fun shapeOf(element: JsonElement, key: String? = null): String = when (element) {
            is JsonNull -> "null"
            is JsonObject -> element.entries.joinToString(", ", "{", "}") { (k, v) -> "$k: ${shapeOf(v, k)}" }
            is JsonArray -> "[${element.size}]" + element.joinToString(", ", "(", ")") { shapeOf(it) }
            is JsonPrimitive -> when {
                element.isString && (element.content.length <= 1 || key in SAFE_STRING_KEYS) ->
                    "\"${element.content}\""
                element.isString -> "str(${element.content.length})"
                element.content == "true" || element.content == "false" -> element.content
                else -> "num"
            }
        }

        /** 값을 그대로 보여도 되는 문자열 필드 (개인정보가 아닌 코드·상태 값) */
        private val SAFE_STRING_KEYS = setOf("resultCode", "resultMsg", "svcTypCd", "svcUnitCd")
    }
}
