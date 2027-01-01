package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface JobDao {
  @Query("SELECT * FROM investigation_jobs ORDER BY createdAt DESC")
  fun getAllJobs(): Flow<List<JobEntity>>

  @Query("SELECT * FROM investigation_jobs WHERE jobId = :jobId LIMIT 1")
  suspend fun getJobById(jobId: String): JobEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertOrUpdate(job: JobEntity)

  @Query("DELETE FROM investigation_jobs WHERE jobId = :jobId")
  suspend fun deleteJob(jobId: String)

  @Query("DELETE FROM investigation_jobs")
  suspend fun clearAll()
}
