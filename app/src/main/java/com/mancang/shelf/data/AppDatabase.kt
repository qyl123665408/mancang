package com.mancang.shelf.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ComicEntity::class,
        ChapterEntity::class,
        PageEntity::class,
        ProgressEntity::class,
        ShelfMemberEntity::class,
        ChapterReadStateEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao
    abstract fun chapterDao(): ChapterDao
    abstract fun pageDao(): PageDao
    abstract fun progressDao(): ProgressDao
    abstract fun readStateDao(): ReadStateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * 1.0 → 2.0 的显式迁移（禁止清空重建）：
         *  - comics 增加 detailCoverFileName（默认 NULL，详情大图回退到原书架封面，无需重新上传）
         *  - progress 增加 pageOffsetRatio（默认 0）
         *  - 新建 shelf_members，并把现有全部漫画（含回收站里的）加入个人书架
         *  - 新建 chapter_read_state，并把现有阅读进度映射为对应章节的「阅读中」
         * 旧数据与回收站记录全部保留。
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `detailCoverFileName` TEXT")
                db.execSQL("ALTER TABLE `progress` ADD COLUMN `pageOffsetRatio` REAL NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `shelf_members` (" +
                        "`comicId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`comicId`), " +
                        "FOREIGN KEY(`comicId`) REFERENCES `comics`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `chapter_read_state` (" +
                        "`chapterId` INTEGER NOT NULL, `comicId` INTEGER NOT NULL, " +
                        "`state` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`chapterId`), " +
                        "FOREIGN KEY(`chapterId`) REFERENCES `chapters`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chapter_read_state_comicId` ON `chapter_read_state` (`comicId`)")
                // 升级时把现有漫画全部加入个人书架
                db.execSQL(
                    "INSERT OR IGNORE INTO `shelf_members` (`comicId`, `addedAt`) " +
                        "SELECT `id`, `createdAt` FROM `comics`"
                )
                // 现有阅读进度映射为对应章节的「阅读中」（1）
                db.execSQL(
                    "INSERT OR REPLACE INTO `chapter_read_state` (`chapterId`, `comicId`, `state`, `updatedAt`) " +
                        "SELECT p.`chapterId`, p.`comicId`, 1, p.`updatedAt` FROM `progress` p " +
                        "JOIN `chapters` ch ON ch.`id` = p.`chapterId`"
                )
            }
        }

        /**
         * 2.0 → 2.1 的显式迁移（Room 3，禁止清空重建）：
         *  - chapters 增加 chapterCoverMode（默认 0 = 自动倒数第二张，旧章节全部沿用 v2.0.1 规则）、chapterCoverFileName（可空）
         *  - progress 增加 chapterPercent（可空；旧记录保持 NULL，界面回退显示「第 N / M 张」，下次阅读后补齐）
         * 原有漫画、章节、图片 ID、排序、双封面、书架、页内位置、阅读状态与回收站记录全部保留。
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `chapters` ADD COLUMN `chapterCoverMode` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `chapters` ADD COLUMN `chapterCoverFileName` TEXT")
                db.execSQL("ALTER TABLE `progress` ADD COLUMN `chapterPercent` REAL")
            }
        }

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "mancang.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}