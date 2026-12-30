package com.zenkit.comics.data

import android.content.Context
import androidx.room.withTransaction

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database: ComicDatabase by lazy { ComicDatabase.build(appContext) }

    val fileStore: ComicFileStore by lazy { ComicFileStore(appContext) }

    val repository: ComicRepository by lazy {
        RoomComicRepository(
            comicDao = database.comicDao(),
            progressDao = database.progressDao(),
            bookmarkDao = database.bookmarkDao(),
            fileStore = fileStore,
            transaction = { block -> database.withTransaction { block() } },
        )
    }

    val importer: ComicImporter by lazy {
        ComicImporter(
            resolver = appContext.contentResolver,
            fileStore = fileStore,
            repository = repository,
        )
    }

    val imageLoader: PageImageLoader by lazy { PageImageLoader(appContext) }

    val settingsStore: SettingsStore by lazy { SettingsStore(appContext.comicsSettingsDataStore) }
}
