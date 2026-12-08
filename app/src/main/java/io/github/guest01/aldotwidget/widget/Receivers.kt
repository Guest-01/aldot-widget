package io.github.guest01.aldotwidget.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import io.github.guest01.aldotwidget.AldotApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

// 위젯 목록의 항목 하나 = 수신기 하나 + 메타데이터 XML 하나 (매니페스트에 각각 등록).
// 세 수신기 모두 같은 위젯(UsageWidget)을 쓴다. 차이는 처음 놓이는 크기와 목록의 이름·미리보기뿐이고,
// 놓은 뒤 크기를 바꾸면 모양이 크기에 맞게 바뀐다 (2×2를 넓히면 막대 세 줄 모양).
// 수신기 클래스 이름을 바꾸거나 지우면 이미 홈 화면에 놓인 그 위젯이 사라지므로 주의한다.

/** 세 수신기 공통: 위젯을 지우면 그 위젯에 고른 회선도 지운다 */
abstract class UsageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = UsageWidget()

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        val lineChoices = (context.applicationContext as AldotApp).container.lineChoices
        // 지우는 일은 짧아서 기다리지 않는다. 혹시 못 지워도 남은 값은 쓰이지 않는다 (위젯 번호는 다시 쓰이지 않는다)
        CoroutineScope(Dispatchers.IO).launch { lineChoices.removeWidgets(appWidgetIds) }
    }
}

/** 1×1: 데이터 고리 */
class TinyWidgetReceiver : UsageWidgetReceiver()

/** 2×1: 고리와 데이터 남은 양 */
class CompactWidgetReceiver : UsageWidgetReceiver()

/** 2×2: 데이터 크게 + 음성·문자 */
class SquareWidgetReceiver : UsageWidgetReceiver()

val allWidgetReceivers = listOf(
    TinyWidgetReceiver::class,
    CompactWidgetReceiver::class,
    SquareWidgetReceiver::class,
)
