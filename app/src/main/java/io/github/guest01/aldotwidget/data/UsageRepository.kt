package io.github.guest01.aldotwidget.data

import io.github.guest01.aldotwidget.data.api.AldotApi
import io.github.guest01.aldotwidget.data.api.AldotException
import java.time.Instant

/** 계정 전체를 한 번 조회한 결과: 회선 목록과 조회에 성공한 회선의 사용량 */
data class AccountUsage(
    val lines: List<Line>,
    /** entrId → 사용량. 볼 수 없는 회선과 이번에 조회하지 못한 회선(대표회선 말고)은 빠져 있다 */
    val snapshots: Map<String, UsageSnapshot>,
) {
    val representative: Line get() = lines.first { it.representative }
}

/**
 * 화면(ViewModel)·위젯·백그라운드 작업이 공통으로 쓰는 데이터 진입점.
 */
class UsageRepository(private val api: AldotApi) {

    /**
     * 회선 정보 → 조회할 수 있는 회선마다 실시간 사용량.
     * 대표회선 조회가 실패하면 예외를 그대로 던진다 (갱신 실패). 다른 회선의 서버 오류는 그 회선만 건너뛰고
     * 이전 값을 쓰게 둔다. 로그인 만료와 네트워크 오류는 어느 회선에서든 전체 실패다.
     */
    suspend fun fetchAccount(now: () -> Instant = Instant::now): AccountUsage {
        val lines = api.lineInfo().toLines()
        if (lines.isEmpty()) throw AldotException.NoLine()
        val snapshots = buildMap {
            for (line in lines) {
                if (!line.queryable) continue
                try {
                    put(line.entrId, api.realTime(line.entrId, line.xuserId).toSnapshot(line, now()))
                } catch (e: AldotException.Server) {
                    // 대표회선이 아니면 이 회선만 건너뛴다 (화면·위젯에는 이전 값이 남는다)
                    if (line.representative) throw e
                }
            }
        }
        return AccountUsage(lines, snapshots)
    }

    /** 로그인을 2시간 연장한다. */
    suspend fun extendSession() = api.refreshSession()

    /** 로그인된 상태인지 가볍게 확인한다 (회선 정보 API가 성공하는지). */
    suspend fun isLoggedIn(): Boolean = try {
        api.lineInfo()
        true
    } catch (e: AldotException.NeedLogin) {
        false
    }
}
