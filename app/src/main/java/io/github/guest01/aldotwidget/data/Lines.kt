package io.github.guest01.aldotwidget.data

import io.github.guest01.aldotwidget.data.api.LineDto
import io.github.guest01.aldotwidget.data.api.LineInfoResponse
import kotlinx.serialization.Serializable

/**
 * 계정의 회선 하나. 앱 화면의 회선 칩, 위젯 회선 고르기, 위젯마다 연결된 회선을 찾을 때 쓴다.
 * 전화번호는 알닷이 가려서 준 것(010-12**-34**)만 저장한다.
 */
@Serializable
data class Line(
    /** 가입 ID. 회선을 구별하는 값이고 위젯마다 이 값을 저장한다 */
    val entrId: String,
    /** real-time 조회에 같이 보내는 값 */
    val xuserId: String,
    val phoneMasked: String? = null,
    val partnerName: String? = null,
    val planName: String? = null,
    /** 대표회선 (알닷의 erpEntrSvcInfo) */
    val representative: Boolean = false,
    /** false면 파트너사가 사용량을 주지 않아 볼 수 없는 회선 */
    val queryable: Boolean = true,
    val prepaid: Boolean = false,
    val child: Boolean = false,
)

/**
 * lineInfo 응답 → 회선 목록. 대표회선을 맨 앞에 두고 나머지는 서버 순서대로.
 * 대표회선은 목록의 첫 번째라고 가정하지 않고 erpEntrSvcInfo로 찾는다 (없으면 첫 번째 회선).
 */
fun LineInfoResponse.toLines(): List<Line> {
    val valid = entrSvcList.orEmpty().filter { !it.entrId.isNullOrBlank() && !it.xuserId.isNullOrBlank() }
    if (valid.isEmpty()) return emptyList()
    val repId = erpEntrSvcInfo?.entrId?.takeIf { id -> valid.any { it.entrId == id } } ?: valid.first().entrId
    val lines = valid.distinctBy { it.entrId }.map { it.toLine(representative = it.entrId == repId) }
    return lines.sortedByDescending { it.representative }
}

private fun LineDto.toLine(representative: Boolean) = Line(
    entrId = entrId!!,
    xuserId = xuserId!!,
    phoneMasked = encnTlno,
    partnerName = mvnopPtnNm,
    planName = ppNm,
    representative = representative,
    queryable = ptnSlcrOfrYn != "N",
    prepaid = ppayAcntYn == "Y",
    child = childYn == "Y",
)

/** 회선을 짧게 부르는 글자. 안드로이드에 의존하지 않게 분리해서 단위 테스트한다. */
object LineLabels {

    /** 홈 화면 칩: 가운데·끝 자리. "010-12**-34**" → "12**-34**" */
    fun chip(line: Line): String {
        val parts = parts(line) ?: return line.partnerName ?: "회선"
        return parts.drop(1).joinToString("-").ifEmpty { parts.joinToString("-") }
    }

    /**
     * 위젯 시각 줄 앞에 붙이는 끝자리. "010-12**-34**" → "34**".
     * 다른 회선과 끝자리가 같으면 가운데 자리까지 ("12**-34**"). 회선이 하나뿐이면 null (붙이지 않는다).
     */
    fun widgetTag(line: Line, lines: List<Line>): String? {
        if (lines.size < 2) return null
        val parts = parts(line) ?: return line.partnerName
        val last = parts.last()
        val clash = lines.any { it.entrId != line.entrId && parts(it)?.lastOrNull() == last }
        return if (clash) chip(line) else last
    }

    private fun parts(line: Line): List<String>? =
        line.phoneMasked?.split('-')?.map { it.trim() }?.filter { it.isNotEmpty() }?.takeIf { it.isNotEmpty() }
}
