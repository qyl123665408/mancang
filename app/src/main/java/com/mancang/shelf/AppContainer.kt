package com.mancang.shelf

import android.app.Application
import android.content.Context
import com.mancang.shelf.data.AppDatabase
import com.mancang.shelf.data.BackupManager
import com.mancang.shelf.data.ImageStore
import com.mancang.shelf.data.LibraryRepository

/** 全局依赖容器：数据库、图片存储、书架仓库与备份管理。 */
class AppContainer(context: Context) {
    val db: AppDatabase = AppDatabase.get(context)
    val imageStore: ImageStore = ImageStore(context)
    val repo: LibraryRepository = LibraryRepository(db, imageStore)
    val backup: BackupManager = BackupManager(db, imageStore)
}

class MancangApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}