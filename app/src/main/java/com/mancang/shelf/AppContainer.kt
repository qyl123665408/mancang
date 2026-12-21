package com.mancang.shelf

import android.app.Application
import android.content.Context
import com.mancang.shelf.data.AppDatabase
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository
import com.mancang.shelf.data.UpdateManager
import com.mancang.shelf.data.UserPreferences

/** 全局依赖容器：数据库、图片存储、用户偏好、仓库、备份管理与更新检查。 */
class AppContainer(context: Context) {
    val db: AppDatabase = AppDatabase.get(context)
    val imageStore: ImageStore = ImageStore(context)
    val prefs: UserPreferences = UserPreferences(context)
    val repo: LibraryRepository = LibraryRepository(db, imageStore, prefs)
    val backup: BackupManager = BackupManager(db, imageStore, prefs)
    val updateManager: UpdateManager = UpdateManager(context, prefs)
}

class MancangApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}