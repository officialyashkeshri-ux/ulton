package com.jarvis.ai.data

import com.jarvis.ai.data.db.ActionLogEntity
import com.jarvis.ai.data.db.JarvisDatabase
import com.jarvis.ai.data.db.MemoryEntity
import com.jarvis.ai.data.db.MessageEntity
import com.jarvis.core.model.ToolCall
import com.jarvis.core.model.ToolResult
import com.jarvis.core.safety.SensitiveDataFilter
import com.jarvis.core.safety.TextNormalizer
import kotlinx.coroutines.flow.Flow

/**
 * User-controlled memory. Every write goes through [SensitiveDataFilter] so passwords, OTPs,
 * PINs and card numbers are never stored, even if the user or the AI asks.
 */
class MemoryRepository(private val db: JarvisDatabase) {

    sealed interface SaveResult {
        data class Saved(val key: String, val updated: Boolean) : SaveResult
        data object RejectedSensitive : SaveResult
        data object Invalid : SaveResult
    }

    val memories: Flow<List<MemoryEntity>> = db.memories().observeAll()
    fun recentMessages(limit: Int = 200) = db.messages().observeRecent(limit)
    fun recentActions(limit: Int = 100) = db.actions().observeRecent(limit)
    fun topCommands(limit: Int = 12) = db.commands().observeTop(limit)

    suspend fun allMemories(): List<MemoryEntity> = db.memories().all()

    suspend fun remember(key: String, value: String, category: String = "fact"): SaveResult {
        val k = key.trim().lowercase().take(80)
        val v = value.trim().take(500)
        if (k.isBlank() || v.isBlank()) return SaveResult.Invalid
        if (SensitiveDataFilter.containsSensitive("$k $v")) return SaveResult.RejectedSensitive
        val existing = db.memories().byKey(k)
        return if (existing != null) {
            db.memories().update(existing.copy(value = v, category = category, updatedAt = System.currentTimeMillis()))
            SaveResult.Saved(k, updated = true)
        } else {
            db.memories().insert(MemoryEntity(key = k, value = v, category = category))
            SaveResult.Saved(k, updated = false)
        }
    }

    suspend fun edit(memory: MemoryEntity, newKey: String, newValue: String): SaveResult {
        if (SensitiveDataFilter.containsSensitive("$newKey $newValue")) return SaveResult.RejectedSensitive
        if (newKey.isBlank() || newValue.isBlank()) return SaveResult.Invalid
        db.memories().update(memory.copy(key = newKey.trim().lowercase(), value = newValue.trim(), updatedAt = System.currentTimeMillis()))
        return SaveResult.Saved(newKey, updated = true)
    }

    suspend fun forget(fragment: String): Int = db.memories().deleteMatching(fragment.trim().lowercase())
    suspend fun delete(id: Long) = db.memories().delete(id)
    suspend fun clearMemories() = db.memories().clear()

    // ------------------------------------------------------------ conversation history
    suspend fun addMessage(role: String, text: String) {
        // Never persist anything that looks like a secret.
        val safe = SensitiveDataFilter.redactCodes(text)
        db.messages().insert(MessageEntity(role = role, text = safe.take(4000)))
    }

    suspend fun recentForContext(limit: Int = 12): List<MessageEntity> = db.messages().recent(limit)
    suspend fun clearHistory() = db.messages().clear()

    // ------------------------------------------------------------ transparency log
    suspend fun logAction(call: ToolCall, result: ToolResult) {
        val args = call.args.entries.joinToString(", ") { (k, v) ->
            val value = if (k == "message" || k == "text") "\"${v.toString().take(60)}\"" else v.toString()
            "$k=$value"
        }
        db.actions().insert(
            ActionLogEntity(
                tool = call.name, args = SensitiveDataFilter.redactCodes(args), success = result.success,
                message = SensitiveDataFilter.redactCodes(result.message).take(300), source = call.source.name, verified = result.verified,
            ),
        )
    }

    suspend fun clearActionLog() = db.actions().clear()

    // ------------------------------------------------------------ frequently used commands
    suspend fun recordCommand(text: String) {
        val normalized = TextNormalizer.normalize(text)
        if (normalized.isBlank() || normalized.length > 60 || SensitiveDataFilter.containsSensitive(normalized)) return
        val now = System.currentTimeMillis()
        db.commands().ensure(normalized, now)
        db.commands().bump(normalized, now)
    }

    suspend fun deleteCommand(command: String) = db.commands().delete(command)
    suspend fun clearCommands() = db.commands().clear()

    suspend fun pruneOlderThan(days: Int): Int {
        val before = System.currentTimeMillis() - days * 24L * 3600_000L
        return db.messages().deleteOlderThan(before) + db.actions().deleteOlderThan(before)
    }

    suspend fun wipeEverything() {
        clearMemories(); clearHistory(); clearActionLog(); clearCommands()
    }
}
