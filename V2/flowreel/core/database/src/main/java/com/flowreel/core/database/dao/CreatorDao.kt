package com.flowreel.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.flowreel.core.database.entity.CreatorEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CreatorDao {
    @Query("SELECT * FROM creators WHERE id = :creatorId")
    fun observe(creatorId: String): Flow<CreatorEntity?>

    @Query("SELECT * FROM creators WHERE id = :creatorId")
    suspend fun getById(creatorId: String): CreatorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(creator: CreatorEntity)

    @Query("UPDATE creators SET isSubscribed = :isSubscribed WHERE id = :creatorId")
    suspend fun setSubscribed(creatorId: String, isSubscribed: Boolean)

    @Query("SELECT * FROM creators WHERE isSubscribed = 1")
    fun observeSubscribed(): Flow<List<CreatorEntity>>

    @Query("UPDATE creators SET isSubscribed = 0")
    suspend fun clearSubscriptions()

    /**
     * The server's list is the truth: anything we had marked subscribed that
     * isn't in it (unsubscribed on another device) must stop showing as
     * subscribed here, which upserting the returned rows alone would miss.
     * One transaction so a crash can't leave the list half-cleared.
     */
    @Transaction
    suspend fun replaceSubscriptions(creators: List<CreatorEntity>) {
        clearSubscriptions()
        creators.forEach { upsert(it) }
    }
}
