package com.zenkit.comics.data

import com.zenkit.comics.domain.source.SourceDemo
import com.zenkit.comics.domain.source.SourceParseResult
import com.zenkit.comics.domain.source.SourceRuleParser
import com.zenkit.comics.domain.source.SourceSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SourceRepositoryTest {
    private class FakeSourceDao : SourceDao {
        private val items = MutableStateFlow<Map<String, SourceEntity>>(emptyMap())

        override fun observeAll(): Flow<List<SourceEntity>> = MutableStateFlow(
            items.value.values.sortedWith(compareByDescending<SourceEntity> { it.updatedAt }.thenBy { it.name }),
        )

        override suspend fun get(id: String): SourceEntity? = items.value[id]

        override suspend fun getAll(): List<SourceEntity> =
            items.value.values.sortedWith(compareByDescending<SourceEntity> { it.updatedAt }.thenBy { it.name })

        override suspend fun upsert(entity: SourceEntity) {
            items.value = items.value + (entity.id to entity)
        }

        override suspend fun setEnabled(id: String, enabled: Boolean, now: Long) {
            val existing = items.value[id] ?: return
            items.value = items.value + (id to existing.copy(enabled = enabled, updatedAt = now))
        }

        override suspend fun delete(id: String) {
            items.value = items.value - id
        }
    }

    private val demoRule = (SourceRuleParser.parse(SourceDemo.TEMPLATE_JSON) as SourceParseResult.Valid).rule

    @Test
    fun `saveSource stores summary and raw json and re-save keeps enabled and importedAt`() = runBlocking<Unit> {
        val repo = RoomSourceRepository(FakeSourceDao())

        repo.saveSource(demoRule, SourceDemo.TEMPLATE_JSON, now = 100L)
        val stored = repo.getStoredSource(demoRule.id)
        assertNotNull(stored)
        assertEquals(demoRule.name, stored.summary.name)
        assertEquals(demoRule.version, stored.summary.version)
        assertEquals(SourceDemo.TEMPLATE_JSON.trim(), stored.ruleJson)
        assertTrue(stored.summary.enabled)
        assertEquals(100L, stored.summary.importedAt)
        assertEquals(100L, stored.summary.updatedAt)

        repo.setEnabled(demoRule.id, false, now = 200L)
        assertEquals(false, repo.observeSources().first().single().enabled)

        // 重新导入（更新）时保留禁用状态与首次导入时间，只刷新内容与更新时间
        val renamedJson = SourceDemo.TEMPLATE_JSON.replace(SourceDemo.TEMPLATE_NAME, "改名")
        repo.saveSource(demoRule.copy(name = "改名"), renamedJson, now = 300L, enabled = true)
        val updated = repo.getStoredSource(demoRule.id)
        assertNotNull(updated)
        assertEquals("改名", updated.summary.name)
        assertFalse(updated.summary.enabled)
        assertEquals(100L, updated.summary.importedAt)
        assertEquals(300L, updated.summary.updatedAt)

        val rule = repo.getSource(demoRule.id)
        assertNotNull(rule)
        assertEquals("改名", rule.name)

        repo.deleteSource(demoRule.id)
        assertNull(repo.getSource(demoRule.id))
        assertNull(repo.getStoredSource(demoRule.id))
        assertTrue(repo.observeSources().first().isEmpty())
    }

    @Test
    fun `saveSource with enabled false and invalid stored json returns null rule`() = runBlocking<Unit> {
        val dao = FakeSourceDao()
        val repo = RoomSourceRepository(dao)
        repo.saveSource(demoRule, SourceDemo.TEMPLATE_JSON, now = 1L, enabled = false)
        assertFalse(repo.observeSources().first().single().enabled)

        dao.upsert(
            SourceEntity(
                id = "broken.source",
                name = "损坏",
                version = "1.0",
                description = "",
                enabled = true,
                ruleJson = "{ not json",
                importedAt = 1L,
                updatedAt = 1L,
            ),
        )
        assertNull(repo.getSource("broken.source"))
        assertNotNull(repo.getStoredSource("broken.source"))
    }

    @Test
    fun `restoreSource keeps enabled state and timestamps and getAllStoredSources lists every source`() =
        runBlocking<Unit> {
            val repo = RoomSourceRepository(FakeSourceDao())
            val restored = StoredSource(
                summary = SourceSummary(
                    id = "restored.source",
                    name = "恢复的图源",
                    version = "2.1",
                    description = "来自备份",
                    enabled = false,
                    importedAt = 11L,
                    updatedAt = 22L,
                ),
                ruleJson = "  ${SourceDemo.TEMPLATE_JSON.trim()}  ",
            )
            repo.restoreSource(restored)
            repo.saveSource(demoRule, SourceDemo.TEMPLATE_JSON, now = 5L)

            val stored = repo.getStoredSource("restored.source")
            assertNotNull(stored)
            assertEquals(restored.summary, stored.summary)
            assertEquals(SourceDemo.TEMPLATE_JSON.trim(), stored.ruleJson)

            val all = repo.getAllStoredSources()
            assertEquals(2, all.size)
            assertEquals("restored.source", all.first().summary.id)
            assertEquals(setOf("restored.source", demoRule.id), all.map { it.summary.id }.toSet())
        }
}
