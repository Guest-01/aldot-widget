package io.github.guest01.aldotwidget.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.guest01.aldotwidget.data.api.AldotJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import java.io.IOException

enum class SyncStatus {
    /** 아직 한 번도 조회하지 않음 */
    NEVER,
    OK,
    NEED_LOGIN,
    ERROR,
}

/**
 * 앱 화면과 위젯이 함께 보는 상태. 마지막 성공 스냅샷과 마지막 시도 결과를 같이 들고 있다.
 *
 * 회선이 여러 개면 lines에 모든 회선, snapshots에 회선별 사용량(entrId → 스냅샷)이 있다.
 * snapshot은 대표회선의 사용량이다. 1.0.x에서 저장한 상태(snapshot만 있음)도 그대로 읽히도록 남겨 둔다.
 */
@Serializable
data class UsageState(
    /** 대표회선의 마지막 사용량 */
    val snapshot: UsageSnapshot? = null,
    val status: SyncStatus = SyncStatus.NEVER,
    val errorMessage: String? = null,
    /** 직접 누른 새로고침이 진행 중이면 그 시작 시각 (위젯의 "갱신 중" 표시) */
    val refreshingSince: Long? = null,
    /** 마지막으로 새로고침을 직접 누른 시각 (1분 제한, RefreshPolicy) */
    val lastRequestedAt: Long? = null,
    /** 계정의 회선 목록 (대표회선이 맨 앞). 1.0.x에서 저장한 상태에는 없다 */
    val lines: List<Line> = emptyList(),
    /** 회선별 마지막 사용량. 볼 수 없는 회선은 없다 */
    val snapshots: Map<String, UsageSnapshot> = emptyMap(),
) {
    val representative: Line? get() = lines.firstOrNull { it.representative } ?: lines.firstOrNull()

    /** 회선이 둘 이상인 계정인지 (회선 칩·위젯 회선 고르기를 보여 줄지) */
    val multiLine: Boolean get() = lines.size >= 2

    fun line(entrId: String?): Line? = entrId?.let { id -> lines.firstOrNull { it.entrId == id } }

    /** 그 회선의 사용량. null이면 대표회선 (회선 목록이 없던 1.0.x 상태도 여기서 대표회선 값이 나온다) */
    fun snapshotFor(entrId: String?): UsageSnapshot? =
        if (entrId == null) representative?.let { snapshots[it.entrId] } ?: snapshot else snapshots[entrId]
}

// 파일 하나당 DataStore 인스턴스는 프로세스에 하나만 있어야 한다. 최상위 위임 프로퍼티로 만드는 게 표준 방식이다.
private val Context.usageDataStore: DataStore<Preferences> by preferencesDataStore(name = "usage")

/** 사용량 상태를 DataStore에 JSON 한 덩어리로 저장한다. */
class UsageStore(context: Context) {

    private val dataStore = context.applicationContext.usageDataStore

    /** 값이 바뀔 때마다 새 상태를 내보내는 스트림. 구독하는 화면·위젯이 자동으로 다시 그려진다. */
    val state: Flow<UsageState> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { prefs -> decode(prefs[KEY]) }

    suspend fun update(transform: (UsageState) -> UsageState) {
        dataStore.edit { prefs ->
            prefs[KEY] = UsageStateJson.encode(transform(decode(prefs[KEY])))
        }
    }

    // 저장된 JSON이 깨졌거나 형식이 바뀌었으면 처음 상태로 시작한다
    private fun decode(json: String?): UsageState =
        json?.let { runCatching { UsageStateJson.decode(it) }.getOrNull() } ?: UsageState()

    private companion object {
        val KEY = stringPreferencesKey("usage_state")
    }
}

/** 저장 형식 변환. 안드로이드에 의존하지 않게 분리해서 단위 테스트한다. */
object UsageStateJson {
    fun encode(state: UsageState): String = AldotJson.encodeToString(UsageState.serializer(), state)
    fun decode(json: String): UsageState = AldotJson.decodeFromString(UsageState.serializer(), json)
}
