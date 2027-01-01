package com.zenkit.comics.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "sources")
data class SourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val ruleJson: String,
    val importedAt: Long,
    val updatedAt: Long,
)

fun SourceEntity.toSummary(): SourceSummary = SourceSummary(
    id = id,
    name = name,
    version = version,
    description = description,
    enabled = enabled,
    importedAt = importedAt,
    updatedAt = updatedAt,
)

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY updatedAt DESC, name ASC")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: String): SourceEntity?

    @Query("SELECT * FROM sources ORDER BY updatedAt DESC, name ASC")
    suspend fun getAll(): List<SourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: SourceEntity)

    @Query("UPDATE sources SET enabled = :enabled, updatedAt = :now WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean, now: Long)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: String)
}
