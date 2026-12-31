package com.zh.jianji

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zh.jianji.data.repo.ThemeMode
import com.zh.jianji.ui.AppNav
import com.zh.jianji.ui.theme.JianJiTheme
import com.zh.jianji.widget.WidgetNavigation
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    /** 小部件点击带来的目标页，由 AppNav 消费一次后清空。 */
    private val widgetRoute = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 旋转/配置变更重建时不重复跳转；冷启动才从启动 Intent 读取目标
        if (savedInstanceState == null) {
            widgetRoute.value = WidgetNavigation.destinationFrom(intent)
        }
        enableEdgeToEdge()
        val container = (application as JianJiApplication).container
        setContent {
            val themeMode by container.settingsRepository.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            val widgetDestination by widgetRoute.collectAsStateWithLifecycle()
            JianJiTheme(themeMode = themeMode) {
                AppNav(
                    widgetDestination = widgetDestination,
                    onWidgetDestinationHandled = { widgetRoute.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        widgetRoute.value = WidgetNavigation.destinationFrom(intent)
    }
}
