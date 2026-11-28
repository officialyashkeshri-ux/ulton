package com.yash.jarvis.memory

import kotlinx.coroutines.flow.Flow

class MemoryRepository(private val db: JarvisDatabase) {
    val memories: Flow<List<MemoryEntity>> = db.memoryDao().observeAll()
    val messages: Flow<List<MessageEntity>> = db.messageDao().observeAll()
    val topCommands: Flow<List<CommandStatEntity>> = db.commandStatDao().observeTop(10)

    /** @return false if refused because it looked like a secret. */
    suspend fun remember(category: String, content: String): Boolean {
        if (content.isBlank() || SensitiveDataFilter.isSensitive(content)) return false
        db.memoryDao().insert(MemoryEntity(category = category, content = content.trim()))
        return true
    }

    suspend fun updateMemory(m: MemoryEntity, newContent: String): Boolean {
        if (SensitiveDataFilter.isSensitive(newContent)) return false
        db.memoryDao().update(m.copy(content = newContent.trim()))
        return true
    }

    suspend fun deleteMemory(id: Long) = db.memoryDao().delete(id)
    suspend fun clearMemories() = db.memoryDao().clear()

    suspend fun recentMemories(limit: Int = 30) = db.memoryDao().recent(limit)

    suspend fun logMessage(role: String, text: String) {
        db.messageDao().insert(MessageEntity(role = role, text = SensitiveDataFilter.redact(text)))
    }

    suspend fun recentMessages(limit: Int) = db.messageDao().recent(limit)
    suspend fun clearHistory() = db.messageDao().clear()

    suspend fun countCommand(command: String) {
        val dao = db.commandStatDao()
        val existing = dao.get(command)
        dao.upsert(
            CommandStatEntity(
                command = command,
                count = (existing?.count ?: 0) + 1,
                lastUsed = System.currentTimeMillis(),
            )
        )
    }

    suspend fun clearCommandStats() = db.commandStatDao().clear()
}
