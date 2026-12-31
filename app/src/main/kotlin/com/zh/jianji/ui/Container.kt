package com.zh.jianji.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.zh.jianji.JianJiApplication
import com.zh.jianji.di.AppContainer

/** 从 Application 取出全局依赖容器。 */
@Composable
fun rememberContainer(): AppContainer {
    val context = LocalContext.current
    return remember(context) { (context.applicationContext as JianJiApplication).container }
}
