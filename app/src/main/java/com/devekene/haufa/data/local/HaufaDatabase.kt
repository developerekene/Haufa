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
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

class HaufaTypeConverters {
    @TypeConverter
    fun fromStringList(value: List<String>): String {
        val arr = JSONArray()
        value.forEach { arr.put(it) }
        return arr.toString()
    }

    @TypeConverter
    fun toStringList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            List(arr.length()) { idx -> arr.optString(idx) }
        }.getOrDefault(emptyList())
    }

    @TypeConverter
    fun fromStringMap(value: Map<String, String>): String {
        val obj = JSONObject()
        value.forEach { (k, v) -> obj.put(k, v) }
        return obj.toString()
    }

    @TypeConverter
    fun toStringMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = mutableMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                result[key] = obj.optString(key)
            }
            result
        }.getOrDefault(emptyMap())
    }
}

@Entity(tableName = "local_profiles")
data class LocalProfileEntity(
    @PrimaryKey val userId: String,
    val displayName: String,
    val phoneNumber: String?,
    val about: String,
    val avatarSeed: String,
    val publicKeyBase64: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_contacts")
data class LocalContactEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val contactUid: String,
    val displayName: String,
    val phoneNumber: String?,
    val about: String,
    val publicKeyBase64: String,
    val verifiedSecurityCode: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_chats")
data class LocalChatEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val chatType: String,
    val title: String,
    val description: String,
    val createdBy: String,
    val memberUids: List<String>,
    val memberNames: Map<String, String>,
    val memberPublicKeys: Map<String, String>,
    val lastMessagePreview: String,
    val lastMessageType: String,
    val lastMessageSenderId: String,
    val isPinned: Boolean,
    val isMuted: Boolean,
    val isArchived: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_messages")
data class LocalMessageEntity(
    @PrimaryKey val id: String,
    val chatId: String,
    val ownerUid: String,
    val senderId: String,
    val senderName: String,
    val messageType: String,
    val ciphertext: String,
    val iv: String,
    val encryptedKeys: Map<String, String>,
    val mediaBase64: String?,
    val mediaIv: String?,
    val mediaMimeType: String?,
    val replyToMessageId: String?,
    val replyToPreview: String?,
    val deliveryStatus: String,
    val edited: Boolean,
    val deletedForAll: Boolean,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

@Entity(tableName = "local_statuses")
data class LocalStatusEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val userId: String,
    val userName: String,
    val caption: String,
    val backgroundColorHex: String,
    val imageBase64: String?,
    val createdAtMillis: Long
)

@Entity(tableName = "local_calls")
data class LocalCallEntity(
    @PrimaryKey val id: String,
    val ownerUid: String,
    val callerId: String,
    val callerName: String,
    val calleeId: String,
    val calleeName: String,
    val callType: String,
    val status: String,
    val safetyNumber: String,
    val durationSeconds: Long,
    val createdAtMillis: Long
)

@Dao
interface HaufaDao {
    // Profiles
    @Query("SELECT * FROM local_profiles WHERE userId = :userId LIMIT 1")
    fun observeProfile(userId: String): Flow<LocalProfileEntity?>

    @Query("SELECT * FROM local_profiles WHERE userId = :userId LIMIT 1")
    suspend fun getProfile(userId: String): LocalProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: LocalProfileEntity)

    // Contacts
    @Query("SELECT * FROM local_contacts WHERE ownerUid = :ownerUid ORDER BY displayName ASC")
    fun observeContacts(ownerUid: String): Flow<List<LocalContactEntity>>

    @Query("SELECT * FROM local_contacts WHERE id = :id LIMIT 1")
    suspend fun getContact(id: String): LocalContactEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContact(contact: LocalContactEntity)

    @Query("DELETE FROM local_contacts WHERE id = :contactId")
    suspend fun deleteContact(contactId: String)

    // Chats
    @Query("SELECT * FROM local_chats WHERE ownerUid = :ownerUid ORDER BY isPinned DESC, updatedAtMillis DESC")
    fun observeChats(ownerUid: String): Flow<List<LocalChatEntity>>

    @Query("SELECT * FROM local_chats WHERE id = :chatId LIMIT 1")
    fun observeChat(chatId: String): Flow<LocalChatEntity?>

    @Query("SELECT * FROM local_chats WHERE id = :chatId LIMIT 1")
    suspend fun getChat(chatId: String): LocalChatEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChat(chat: LocalChatEntity)

    @Query("DELETE FROM local_chats WHERE id = :chatId")
    suspend fun deleteChat(chatId: String)

    // Messages
    @Query("SELECT * FROM local_messages WHERE chatId = :chatId AND ownerUid = :ownerUid ORDER BY createdAtMillis ASC")
    fun observeMessages(chatId: String, ownerUid: String): Flow<List<LocalMessageEntity>>

    @Query("SELECT * FROM local_messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessage(messageId: String): LocalMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: LocalMessageEntity)

    @Query("DELETE FROM local_messages WHERE id = :messageId")
    suspend fun deleteMessage(messageId: String)

    @Query("DELETE FROM local_messages WHERE chatId = :chatId")
    suspend fun deleteMessagesForChat(chatId: String)

    // Statuses
    @Query("SELECT * FROM local_statuses WHERE ownerUid = :ownerUid ORDER BY createdAtMillis DESC")
    fun observeStatuses(ownerUid: String): Flow<List<LocalStatusEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: LocalStatusEntity)

    @Query("DELETE FROM local_statuses WHERE id = :statusId")
    suspend fun deleteStatus(statusId: String)

    // Calls
    @Query("SELECT * FROM local_calls WHERE ownerUid = :ownerUid ORDER BY createdAtMillis DESC")
    fun observeCalls(ownerUid: String): Flow<List<LocalCallEntity>>

    @Query("SELECT * FROM local_calls WHERE id = :callId LIMIT 1")
    suspend fun getCall(callId: String): LocalCallEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCall(call: LocalCallEntity)
}

@Database(
    entities = [
        LocalProfileEntity::class,
        LocalContactEntity::class,
        LocalChatEntity::class,
        LocalMessageEntity::class,
        LocalStatusEntity::class,
        LocalCallEntity::class
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(HaufaTypeConverters::class)
abstract class HaufaDatabase : RoomDatabase() {
    abstract fun haufaDao(): HaufaDao

    companion object {
        @Volatile
        private var INSTANCE: HaufaDatabase? = null

        fun getInstance(context: Context): HaufaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HaufaDatabase::class.java,
                    "haufa_local.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
