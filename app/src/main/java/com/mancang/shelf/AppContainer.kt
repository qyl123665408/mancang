package com.mancang.shelf

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import com.mancang.shelf.data.AppDatabase
import com.mancang.shelf.data.AppLockManager
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ComicImporter
import com.mancang.shelf.data.ChapterAutoThumbService
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UserPreferences

/** 全局依赖容器：数据库、图片存储、用户偏好、仓库、备份管理、批量导入与更新检查。 */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val db: AppDatabase = AppDatabase.get(context)
    val imageStore: ImageStore = ImageStore(context)
    val prefs: UserPreferences = UserPreferences(context)
    val appLock: AppLockManager = AppLockManager(context)
    val repo: LibraryRepository = LibraryRepository(db, imageStore, prefs)
    /** 3.4：人物优先章节缩略图（离线检测 + 派生缓存 files/thumbs/chapter_auto） */
    val chapterAutoThumb: ChapterAutoThumbService by lazy { ChapterAutoThumbService(appContext, imageStore) }
    val backup: BackupManager = BackupManager(repo)
    val importer: ComicImporter = ComicImporter(context, repo)
    val updateManager: UpdateManager = UpdateManager(context, prefs)
}

class MancangApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // 3.3：应用锁 —— 任一界面因「最近任务被划掉 / 任务被系统销毁」而非主动 finish、也非配置变更而销毁时，
        // 立即锁定并要求下次进入输入密码（正常按 Home 切后台不销毁 Activity，不会误锁）。
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {
                if (!activity.isFinishing && !activity.isChangingConfigurations) {
                    container.appLock.onTaskRemoved()
                }
            }
        })
        // 3.1：自动检查更新的唯一启动触发点：用户开启自动检查且距上次真正发出请求满 24 小时时，后台检查一次（默认关闭）
        runCatching { container.updateManager.maybeAutoCheck() }
    }
}