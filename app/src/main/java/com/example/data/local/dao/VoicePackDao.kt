package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.VoiceClipEntity
import com.example.data.local.entity.VoicePackEntity
import com.example.data.local.entity.VoicePackWithClips
import kotlinx.coroutines.flow.Flow

@Dao
interface VoicePackDao {

    @Transaction
    @Query("SELECT * FROM voice_packs ORDER BY updatedAtMillis DESC, createdAtMillis DESC")
    fun observeAllPacksWithClips(): Flow<List<VoicePackWithClips>>

    @Transaction
    @Query("SELECT * FROM voice_packs WHERE id = :packId LIMIT 1")
    suspend fun getPackWithClips(packId: String): VoicePackWithClips?

    @Query("SELECT * FROM voice_packs ORDER BY updatedAtMillis DESC")
    suspend fun getAllPacksOnce(): List<VoicePackEntity>

    @Query("SELECT * FROM voice_clips WHERE packId = :packId ORDER BY clipKey ASC")
    suspend fun getClipsForPack(packId: String): List<VoiceClipEntity>

    @Query("SELECT * FROM voice_clips")
    suspend fun getAllClipsOnce(): List<VoiceClipEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPack(pack: VoicePackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClip(clip: VoiceClipEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertClips(clips: List<VoiceClipEntity>)

    @Query("UPDATE voice_packs SET name = :name, updatedAtMillis = :updatedAt WHERE id = :packId")
    suspend fun renamePack(packId: String, name: String, updatedAt: Long)

    @Query("UPDATE voice_packs SET updatedAtMillis = :updatedAt WHERE id = :packId")
    suspend fun touchPack(packId: String, updatedAt: Long)

    @Query("DELETE FROM voice_packs WHERE id = :packId")
    suspend fun deletePack(packId: String)

    @Query("DELETE FROM voice_clips WHERE packId = :packId AND clipKey = :clipKey")
    suspend fun deleteClip(packId: String, clipKey: String)

    @Query("UPDATE voice_clips SET filePath = :newPath WHERE packId = :packId AND clipKey = :clipKey")
    suspend fun updateClipPath(packId: String, clipKey: String, newPath: String)

    @Query("UPDATE voice_packs SET rightsConfirmed = :confirmed, confirmedAt = :confirmedAt, updatedAtMillis = :updatedAt WHERE id = :packId")
    suspend fun updateRightsConfirmed(packId: String, confirmed: Boolean, confirmedAt: Long?, updatedAt: Long)

    @Query("UPDATE voice_packs SET effectPreset = :preset, effectPitchSemitones = :semitones, updatedAtMillis = :updatedAt WHERE id = :packId")
    suspend fun updateEffects(packId: String, preset: String, semitones: Int, updatedAt: Long)
}
