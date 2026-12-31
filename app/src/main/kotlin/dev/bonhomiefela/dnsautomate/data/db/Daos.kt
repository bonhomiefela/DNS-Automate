package dev.bonhomiefela.dnsautomate.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DnsProfileDao {
    @Query("SELECT * FROM dns_profiles ORDER BY isBuiltIn DESC, name ASC")
    fun observeAll(): Flow<List<DnsProfileEntity>>

    @Query("SELECT * FROM dns_profiles")
    suspend fun getAll(): List<DnsProfileEntity>

    @Query("SELECT * FROM dns_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DnsProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DnsProfileEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<DnsProfileEntity>)

    @Query("DELETE FROM dns_profiles WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: String)

    @Query("SELECT COUNT(*) FROM dns_profiles")
    suspend fun count(): Int
}

@Dao
interface AppRuleDao {
    @Query("SELECT * FROM app_rules ORDER BY packageName ASC")
    fun observeAll(): Flow<List<AppRuleEntity>>

    @Query("SELECT * FROM app_rules")
    suspend fun getAll(): List<AppRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppRuleEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AppRuleEntity>)

    @Query("DELETE FROM app_rules WHERE packageName = :packageName")
    suspend fun delete(packageName: String)

    @Query("DELETE FROM app_rules")
    suspend fun clearAll()
}

@Dao
interface SwitchEventDao {
    @Query("SELECT * FROM switch_events ORDER BY timestampMillis DESC LIMIT 200")
    fun observeRecent(): Flow<List<SwitchEventEntity>>

    @Insert
    suspend fun insert(entity: SwitchEventEntity)

    @Query("DELETE FROM switch_events WHERE id NOT IN (SELECT id FROM switch_events ORDER BY timestampMillis DESC LIMIT 500)")
    suspend fun pruneOld()

    @Query("DELETE FROM switch_events")
    suspend fun clearAll()
}
