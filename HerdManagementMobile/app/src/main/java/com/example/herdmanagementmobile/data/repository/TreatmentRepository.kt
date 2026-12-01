package com.example.herdmanagementmobile.data.repository

import com.example.herdmanagementmobile.data.local.dao.TreatmentDao
import com.example.herdmanagementmobile.data.local.entity.TreatmentEntity
import com.example.herdmanagementmobile.data.sync.SyncManager
import com.example.herdmanagementmobile.domain.model.Treatment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TreatmentRepository @Inject constructor(
    private val treatmentDao: TreatmentDao,
    private val syncManager: SyncManager,
) {
    fun observeForAnimal(animalId: Long): Flow<List<Treatment>> =
        treatmentDao.observeForAnimal(animalId).map { list -> list.map(TreatmentEntity::toDomain) }

    suspend fun forAnimal(animalId: Long): List<Treatment> = observeForAnimal(animalId).first()

    /** Wszystkie leczenia stada (m.in. do przypomnień o końcu karencji). */
    suspend fun all(): List<Treatment> =
        treatmentDao.observeAll().first().map(TreatmentEntity::toDomain)

    /** Zapisuje to samo leczenie dla każdej z podanych sztuk (np. szczepienie grupy). */
    suspend fun addForGroup(animalIds: List<Long>, template: Treatment): Int {
        animalIds.forEach { add(template.copy(id = 0L, animalId = it)) }
        return animalIds.size
    }

    suspend fun add(treatment: Treatment): Long {
        val id = treatmentDao.insert(TreatmentEntity.fromDomain(treatment))
        syncManager.enqueueTreatmentCreate(treatment.copy(id = id))
        return id
    }

    suspend fun delete(id: Long) {
        treatmentDao.deleteById(id)
        syncManager.enqueueTreatmentDelete(id)
    }
}
