package com.zenkit.comics.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ComicDao {
    @Query("SELECT * FROM comics")
    fun observeComics(): Flow<List<ComicEntity>>

    @Query("SELECT * FROM comics WHERE id = :bookId")
    suspend fun getComic(bookId: Long): ComicEntity?

    @Query("SELECT * FROM comics ORDER BY id ASC")
    suspend fun getAll(): List<ComicEntity>

    @Query("SELECT * FROM comics WHERE sourceId = :sourceId AND remoteUrl = :remoteUrl LIMIT 1")
    suspend fun findOnlineComic(sourceId: String, remoteUrl: String): ComicEntity?

    @Query("UPDATE comics SET pageCount = :pageCount WHERE id = :bookId")
    suspend fun updatePageCount(bookId: Long, pageCount: Int)

    @Insert
    suspend fun insert(comic: ComicEntity): Long

    @Query("UPDATE comics SET lastReadAt = :lastReadAt WHERE id = :bookId")
    suspend fun updateLastReadAt(bookId: Long, lastReadAt: Long)

    @Query("DELETE FROM comics WHERE id = :bookId")
    suspend fun delete(bookId: Long)
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM reading_progress")
    fun observeAll(): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM reading_progress WHERE bookId = :bookId")
    suspend fun getProgress(bookId: Long): ProgressEntity?

    @Query("SELECT * FROM reading_progress ORDER BY bookId ASC")
    suspend fun getAll(): List<ProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: ProgressEntity)

    @Query("DELETE FROM reading_progress WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY pageIndex ASC, id ASC")
    fun observeBookmarks(bookId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY bookId ASC, pageIndex ASC, id ASC")
    suspend fun getAll(): List<BookmarkEntity>

    @Insert
    suspend fun insert(bookmark: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun delete(bookmarkId: Long)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)
}
