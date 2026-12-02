package com.devekene.haufa.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_chats")
data class CachedChatEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val chatType: String,
    val title: String,
    val description: String,
    val lastMessagePreview: String,
    val lastMessageType: String,
    val lastMessageSenderId: String,
    val updatedAtMillis: Long,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val isArchived: Boolean,
    val memberCount: Int
)

@Entity(tableName = "cached_messages")
data class CachedMessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val ownerUid: String,
    val senderId: String,
    val senderName: String,
    val messageType: String,
    val decryptedText: String,
    val mediaUriOrBase64: String?,
    val deliveryStatus: String,
    val replyToPreview: String?,
    val createdAtMillis: Long,
    val pendingSync: Boolean,
    val edited: Boolean,
    val deletedForAll: Boolean
)

@Entity(tableName = "cached_contacts")
data class CachedContactEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val contactUid: String,
    val displayName: String,
    val phoneNumber: String?,
    val about: String,
    val publicKeyBase64: String,
    val verifiedSecurityCode: Boolean
)

@Dao
interface HaufaCacheDao {
    @Query("SELECT * FROM cached_chats WHERE ownerUid = :ownerUid ORDER BY isPinned DESC, updatedAtMillis DESC")
    fun observeChats(ownerUid: String): Flow<List<CachedChatEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChats(chats: List<CachedChatEntity>)

    @Query("SELECT * FROM cached_messages WHERE chatId = :chatId AND ownerUid = :ownerUid ORDER BY createdAtMillis ASC")
    fun observeMessages(chatId: String, ownerUid: String): Flow<List<CachedMessageEntity>>

    @Query("SELECT * FROM cached_messages WHERE ownerUid = :ownerUid AND pendingSync = 1 ORDER BY createdAtMillis ASC")
    suspend fun getPendingOutboxMessages(ownerUid: String): List<CachedMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessages(messages: List<CachedMessageEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: CachedMessageEntity)

    @Query("DELETE FROM cached_messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String)

    @Query("SELECT * FROM cached_contacts WHERE ownerUid = :ownerUid ORDER BY displayName ASC")
    fun observeContacts(ownerUid: String): Flow<List<CachedContactEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContacts(contacts: List<CachedContactEntity>)
}

@Database(
    entities = [CachedChatEntity::class, CachedMessageEntity::class, CachedContactEntity::class],
    version = 1,
    exportSchema = false
)
abstract class HaufaDatabase : RoomDatabase() {
    abstract fun cacheDao(): HaufaCacheDao

    companion object {
        @Volatile
        private var INSTANCE: HaufaDatabase? = null

        fun getInstance(context: Context): HaufaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HaufaDatabase::class.java,
                    "haufa_offline_cache.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
