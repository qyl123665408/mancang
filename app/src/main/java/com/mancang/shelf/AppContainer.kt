package com.mancang.shelf

import android.app.Application
import android.content.Context
import com.mancang.shelf.data.AppDatabase
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ComicImporter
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
    val repo: LibraryRepository = LibraryRepository(db, imageStore, prefs)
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
        // 2.1：启动时若用户开启了自动检查更新，且距上次尝试满 24 小时，后台静默检查一次（默认关闭）
        runCatching { container.updateManager.maybeAutoCheck() }
    }
}