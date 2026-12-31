package com.zenkit.comics.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [ComicEntity::class, ProgressEntity::class, BookmarkEntity::class, SourceEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class ComicDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao

    abstract fun progressDao(): ProgressDao

    abstract fun bookmarkDao(): BookmarkDao

    abstract fun sourceDao(): SourceDao

    companion object {
        /** v1 → v2：漫画表增加在线图源字段、进度表增加章节字段、新增图源表。 */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `sourceId` TEXT")
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `remoteUrl` TEXT")
                db.execSQL("ALTER TABLE `comics` ADD COLUMN `coverUrl` TEXT")
                db.execSQL("ALTER TABLE `reading_progress` ADD COLUMN `chapterUrl` TEXT")
                db.execSQL("ALTER TABLE `reading_progress` ADD COLUMN `chapterTitle` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `sources` (" +
                        "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `version` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, `enabled` INTEGER NOT NULL, `ruleJson` TEXT NOT NULL, " +
                        "`importedAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
            }
        }

        fun build(context: Context): ComicDatabase = Room.databaseBuilder(
            context.applicationContext,
            ComicDatabase::class.java,
            "comics.db",
        ).addMigrations(MIGRATION_1_2).build()
    }
}
