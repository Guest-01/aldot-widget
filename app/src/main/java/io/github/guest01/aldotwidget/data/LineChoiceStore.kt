package io.github.guest01.aldotwidget.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

// 회선 고르기는 사용량·설정과 다른 파일에 둔다. 로그아웃해도 남겨서, 같은 계정으로 다시 로그인하면 위젯이 그대로 이어진다
// (다른 계정이면 저장된 회선이 목록에 없어서 위젯에 "회선을 찾을 수 없어요"가 뜬다).
private val Context.lineChoiceDataStore: DataStore<Preferences> by preferencesDataStore(name = "line_choices")

/**
 * 어느 회선을 볼지 고른 것들 (값은 모두 회선의 entrId).
 * - 홈 화면: 마지막으로 본 회선
 * - 위젯: 위젯(appWidgetId)마다 고른 회선. 없으면 대표회선을 따른다 (1.0.x에서 놓은 위젯도 그렇다)
 * - 앱의 "홈 화면에 위젯 추가"에서 고른 회선: 런처가 위젯을 놓을 때까지 잠깐 들고 있다
 */
class LineChoiceStore(context: Context) {

    private val dataStore = context.applicationContext.lineChoiceDataStore

    private val data: Flow<Preferences> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }

    val homeLine: Flow<String?> = data.map { it[HOME_LINE] }

    suspend fun setHomeLine(entrId: String) {
        dataStore.edit { it[HOME_LINE] = entrId }
    }

    fun widgetLine(appWidgetId: Int): Flow<String?> = data.map { it[widgetKey(appWidgetId)] }

    suspend fun widgetLineNow(appWidgetId: Int): String? = widgetLine(appWidgetId).first()

    suspend fun setWidgetLine(appWidgetId: Int, entrId: String) {
        dataStore.edit { it[widgetKey(appWidgetId)] = entrId }
    }

    suspend fun removeWidgets(appWidgetIds: IntArray) {
        dataStore.edit { prefs -> appWidgetIds.forEach { prefs.remove(widgetKey(it)) } }
    }

    /** 앱에서 위젯 추가를 요청하기 직전에 고른 회선을 적어 둔다 */
    suspend fun setPendingPin(entrId: String, now: Long = System.currentTimeMillis()) {
        dataStore.edit {
            it[PENDING_PIN_LINE] = entrId
            it[PENDING_PIN_AT] = now
        }
    }

    /**
     * 적어 둔 회선이 아직 유효하면(요청 후 PENDING_PIN_MILLIS 안) 돌려주고 지운다.
     * 런처에 따라 위젯 설정 화면이 열리기도 하고 추가 완료 알림만 오기도 해서, 둘 중 먼저 온 쪽이 가져간다.
     */
    suspend fun takePendingPin(now: Long = System.currentTimeMillis()): String? {
        var taken: String? = null
        dataStore.edit { prefs ->
            val line = prefs[PENDING_PIN_LINE]
            val at = prefs[PENDING_PIN_AT] ?: 0L
            if (line != null && now - at in 0..PENDING_PIN_MILLIS) taken = line
            prefs.remove(PENDING_PIN_LINE)
            prefs.remove(PENDING_PIN_AT)
        }
        return taken
    }

    private companion object {
        val HOME_LINE = stringPreferencesKey("home_line")
        val PENDING_PIN_LINE = stringPreferencesKey("pending_pin_line")
        val PENDING_PIN_AT = longPreferencesKey("pending_pin_at")

        /** 런처의 "홈 화면에 추가할까요?" 창에서 사용자가 고민하는 시간까지 넉넉히 */
        const val PENDING_PIN_MILLIS = 5 * 60_000L

        fun widgetKey(appWidgetId: Int) = stringPreferencesKey("widget_$appWidgetId")
    }
}
