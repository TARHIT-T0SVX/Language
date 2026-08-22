package com.example.data.repository

import com.example.data.local.TranscriptionDao
import com.example.data.model.TranscriptionEntity
import kotlinx.coroutines.flow.Flow

class TranscriptionRepository(private val dao: TranscriptionDao) {

    val allTranscriptions: Flow<List<TranscriptionEntity>> = dao.getAllTranscriptions()
    val favoriteTranscriptions: Flow<List<TranscriptionEntity>> = dao.getFavoriteTranscriptions()
    val totalCount: Flow<Int> = dao.getTranscriptionCount()

    fun search(query: String): Flow<List<TranscriptionEntity>> {
        return dao.searchTranscriptions(query)
    }

    suspend fun getById(id: Long): TranscriptionEntity? {
        return dao.getTranscriptionById(id)
    }

    suspend fun insert(entity: TranscriptionEntity): Long {
        return dao.insertTranscription(entity)
    }

    suspend fun update(entity: TranscriptionEntity) {
        dao.updateTranscription(entity)
    }

    suspend fun delete(entity: TranscriptionEntity) {
        dao.deleteTranscription(entity)
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }

    suspend fun toggleFavorite(id: Long, current: Boolean) {
        dao.updateFavorite(id, !current)
    }
}
