package com.zh.jianji

import android.app.Application
import com.zh.jianji.di.AppContainer

/** 应用入口：只负责创建全局依赖容器。 */
class JianJiApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
