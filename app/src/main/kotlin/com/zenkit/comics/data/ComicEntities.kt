package com.zenkit.comics.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.zenkit.comics.domain.Bookmark
import com.zenkit.comics.domain.Comic
import com.zenkit.comics.domain.ComicFormat
import com.zenkit.comics.domain.ReadingProgress

@Entity(tableName = "comics")
data class ComicEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String?,
    val format: String,
    val sourcePath: String,
    val coverKey: String?,
    val pageCount: Int,
    val importedAt: Long,
    val lastReadAt: Long?,
)

@Entity(tableName = "reading_progress")
data class ProgressEntity(
    @PrimaryKey val bookId: Long,
    val pageIndex: Int,
    val updatedAt: Long,
)

@Entity(tableName = "bookmarks", indices = [Index("bookId")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val pageIndex: Int,
    val createdAt: Long,
)

fun ComicEntity.toDomain(): Comic = Comic(
    id = id,
    title = title,
    author = author,
    format = runCatching { ComicFormat.valueOf(format) }.getOrDefault(ComicFormat.DIRECTORY),
    sourcePath = sourcePath,
    coverKey = coverKey,
    pageCount = pageCount,
    importedAt = importedAt,
    lastReadAt = lastReadAt,
)

fun Comic.toEntity(): ComicEntity = ComicEntity(
    id = id,
    title = title,
    author = author,
    format = format.name,
    sourcePath = sourcePath,
    coverKey = coverKey,
    pageCount = pageCount,
    importedAt = importedAt,
    lastReadAt = lastReadAt,
)

fun ProgressEntity.toDomain(): ReadingProgress = ReadingProgress(
    bookId = bookId,
    pageIndex = pageIndex,
    updatedAt = updatedAt,
)

fun BookmarkEntity.toDomain(): Bookmark = Bookmark(
    id = id,
    bookId = bookId,
    pageIndex = pageIndex,
    createdAt = createdAt,
)
