package com.zenkit.comics.data

import android.content.Context
import androidx.room.withTransaction
import com.zenkit.comics.data.net.OkHttpFetcher
import com.zenkit.comics.data.online.OnlinePageCache
import com.zenkit.comics.domain.source.HttpFetcher
import com.zenkit.comics.domain.source.SourceEngine
import java.io.File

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

    val sourceRepository: SourceRepository by lazy { RoomSourceRepository(database.sourceDao()) }

    val httpFetcher: HttpFetcher by lazy { OkHttpFetcher() }

    val sourceEngine: SourceEngine by lazy { SourceEngine(httpFetcher) }

    val onlineCache: OnlinePageCache by lazy { OnlinePageCache(File(appContext.filesDir, "online"), httpFetcher) }

    val backupService: BackupService by lazy {
        BackupService(
            repository = repository,
            settingsGateway = settingsStore,
            sourceRepository = sourceRepository,
        )
    }
}
