package com.zenkit.comics.data

import com.zenkit.comics.domain.source.SourceRule
import com.zenkit.comics.domain.source.SourceRuleParser
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** 存储中的图源：摘要信息 + 导入时的原始 JSON 文本（编辑时原样回填）。 */
data class StoredSource(
    val summary: SourceSummary,
    val ruleJson: String,
)

/** 在线图源的持久化入口（实现可为 Room 或内存）。 */
interface SourceRepository {
    fun observeSources(): Flow<List<SourceSummary>>

    suspend fun getSource(id: String): SourceRule?

    suspend fun getStoredSource(id: String): StoredSource?

    /** 新增或更新图源；更新时保留原有的启用状态与首次导入时间。 */
    suspend fun saveSource(rule: SourceRule, rawJson: String, now: Long, enabled: Boolean = true)

    suspend fun setEnabled(id: String, enabled: Boolean, now: Long)

    suspend fun deleteSource(id: String)
}

class RoomSourceRepository(private val dao: SourceDao) : SourceRepository {
    override fun observeSources(): Flow<List<SourceSummary>> =
        dao.observeAll().map { list -> list.map { it.toSummary() } }

    override suspend fun getSource(id: String): SourceRule? {
        val entity = dao.get(id) ?: return null
        return SourceRuleParser.parseOrNull(entity.ruleJson)
    }

    override suspend fun getStoredSource(id: String): StoredSource? {
        val entity = dao.get(id) ?: return null
        return StoredSource(summary = entity.toSummary(), ruleJson = entity.ruleJson)
    }

    override suspend fun saveSource(rule: SourceRule, rawJson: String, now: Long, enabled: Boolean) {
        val existing = dao.get(rule.id)
        dao.upsert(
            SourceEntity(
                id = rule.id,
                name = rule.name,
                version = rule.version,
                description = rule.description,
                enabled = existing?.enabled ?: enabled,
                ruleJson = rawJson.trim(),
                importedAt = existing?.importedAt ?: now,
                updatedAt = now,
            ),
        )
    }

    override suspend fun setEnabled(id: String, enabled: Boolean, now: Long) {
        dao.setEnabled(id, enabled, now)
    }

    override suspend fun deleteSource(id: String) {
        dao.delete(id)
    }
}
