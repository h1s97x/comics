package com.zenkit.comics.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [ComicEntity::class, ProgressEntity::class, BookmarkEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class ComicDatabase : RoomDatabase() {
    abstract fun comicDao(): ComicDao

    abstract fun progressDao(): ProgressDao

    abstract fun bookmarkDao(): BookmarkDao

    companion object {
        fun build(context: Context): ComicDatabase = Room.databaseBuilder(
            context.applicationContext,
            ComicDatabase::class.java,
            "comics.db",
        ).build()
    }
}
