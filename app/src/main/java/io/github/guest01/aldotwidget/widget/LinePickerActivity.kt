package io.github.guest01.aldotwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import io.github.guest01.aldotwidget.AldotApp
import io.github.guest01.aldotwidget.AppContainer
import io.github.guest01.aldotwidget.ui.lines.LinePickerMode
import io.github.guest01.aldotwidget.ui.lines.LinePickerScreen
import io.github.guest01.aldotwidget.ui.theme.AldotWidgetTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 위젯 회선 고르기 창 (위젯 설정 화면). 세 가지 경우에 열린다.
 * - 위젯을 홈 화면에 놓을 때: 런처가 연다. 회선이 하나뿐이면 아무것도 묻지 않고 바로 닫는다 (지금까지와 같다).
 * - 놓은 위젯을 길게 눌러 '설정'(widgetFeatures="reconfigurable"을 지원하는 런처)
 * - 고른 회선을 찾을 수 없다는 위젯을 눌렀을 때
 *
 * 런처가 연 경우에는 RESULT_OK를 돌려줘야 위젯이 놓인다 (취소하면 런처가 위젯을 뺀다).
 */
class LinePickerActivity : ComponentActivity() {

    private val appWidgetId by lazy {
        intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
    }

    private val container: AppContainer get() = (application as AldotApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 먼저 '취소'로 정해 둔다. 고르지 않고 나가면 런처가 위젯을 놓지 않는다
        setResult(RESULT_CANCELED, resultIntent())
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        enableEdgeToEdge()
        lifecycleScope.launch {
            // 앱의 "홈 화면에 위젯 추가"에서 이미 회선을 골랐으면 다시 묻지 않는다
            container.lineChoices.takePendingPin()?.let { choose(it); return@launch }
            val state = container.usageStore.state.first()
            // 회선이 하나뿐이거나 아직 로그인 전이면 고를 게 없다 (위젯은 대표회선 또는 로그인 안내를 보여 준다)
            if (!state.multiLine) {
                done()
                return@launch
            }
            val current = container.lineChoices.widgetLineNow(appWidgetId)
            val themeColor = container.settingsStore.current().themeColor
            // 이미 회선을 고른 위젯이거나 위젯에서 눌러 열었으면 '바꾸기'
            val mode = if (current != null || intent.getBooleanExtra(EXTRA_FROM_WIDGET, false)) LinePickerMode.CHANGE else LinePickerMode.PLACE
            setContent {
                AldotWidgetTheme(themeColor = themeColor) {
                    Scaffold(Modifier.fillMaxSize()) { padding ->
                        LinePickerScreen(
                            lines = state.lines,
                            snapshots = state.snapshots,
                            initial = current ?: state.representative?.entrId,
                            mode = mode,
                            onConfirm = { line -> lifecycleScope.launch { choose(line.entrId) } },
                            onClose = ::finish,
                            modifier = Modifier.padding(padding),
                        )
                    }
                }
            }
        }
    }

    private suspend fun choose(entrId: String) {
        applyWidgetLine(this, container, appWidgetId, entrId)
        done()
    }

    private fun done() {
        setResult(RESULT_OK, resultIntent())
        finish()
    }

    private fun resultIntent() = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

    companion object {
        private const val EXTRA_FROM_WIDGET = "from_widget"

        /** 위젯을 눌러 회선을 다시 고를 때 여는 창 */
        fun intent(context: Context, appWidgetId: Int): Intent =
            Intent(context, LinePickerActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(EXTRA_FROM_WIDGET, true)
                // 위젯마다 다른 PendingIntent가 되도록 (extra만 다르면 시스템이 같은 것으로 본다)
                .setData(Uri.parse("aldot://widget/$appWidgetId"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/** 위젯에 회선을 저장하고 바로 다시 그린다 */
internal suspend fun applyWidgetLine(context: Context, container: AppContainer, appWidgetId: Int, entrId: String) {
    container.lineChoices.setWidgetLine(appWidgetId, entrId)
    runCatching {
        val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
        UsageWidget().update(context, glanceId)
    }
}

/**
 * 앱의 "홈 화면에 위젯 추가"가 끝났을 때 런처가 보내는 알림. 앱에서 고른 회선을 새 위젯에 붙인다.
 * (런처에 따라 위젯 설정 창이 먼저 열려서 거기서 이미 붙였을 수도 있다. 그러면 할 일이 없다.)
 */
class WidgetPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val appWidgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val container = (context.applicationContext as AldotApp).container
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                container.lineChoices.takePendingPin()?.let { applyWidgetLine(context, container, appWidgetId, it) }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        /** requestPinAppWidget에 넘기는 콜백. 시스템이 새 위젯 번호를 넣어 보내야 해서 MUTABLE이다 */
        fun callback(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, WidgetPinnedReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
    }
}
