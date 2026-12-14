package com.pocofiles.app.data.local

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

@Entity(tableName = "custom_file_order")
data class CustomOrderEntity(
    @PrimaryKey
    val filePath: String,
    val parentFolderPath: String,
    val sortIndex: Int
)

@Entity(tableName = "pinned_folders")
data class PinnedFolderEntity(
    @PrimaryKey
    val folderPath: String,
    val displayName: String,
    val pinnedAtMs: Long
)

@Entity(tableName = "trash_entries")
data class TrashEntryEntity(
    @PrimaryKey
    val trashFilePath: String,
    val originalPath: String,
    val fileName: String,
    val deletedAtMs: Long,
    val sizeBytes: Long
)

@Dao
interface CustomOrderDao {
    @Query("SELECT * FROM custom_file_order WHERE parentFolderPath = :parentPath ORDER BY sortIndex ASC")
    suspend fun getOrderForParent(parentPath: String): List<CustomOrderEntity>

    @Query("SELECT * FROM custom_file_order WHERE parentFolderPath = :parentPath ORDER BY sortIndex ASC")
    fun observeOrderForParent(parentPath: String): Flow<List<CustomOrderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entries: List<CustomOrderEntity>)

    @Query("DELETE FROM custom_file_order WHERE parentFolderPath = :parentPath")
    suspend fun clearOrderForParent(parentPath: String)

    @Query("DELETE FROM custom_file_order WHERE filePath = :path OR parentFolderPath = :path")
    suspend fun deleteByPath(path: String)
}

@Dao
interface PinnedFolderDao {
    @Query("SELECT * FROM pinned_folders ORDER BY pinnedAtMs DESC")
    fun observePinnedFolders(): Flow<List<PinnedFolderEntity>>

    @Query("SELECT * FROM pinned_folders ORDER BY pinnedAtMs DESC")
    suspend fun getPinnedFolders(): List<PinnedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun pinFolder(folder: PinnedFolderEntity)

    @Query("DELETE FROM pinned_folders WHERE folderPath = :path")
    suspend fun unpinFolder(path: String)
}

@Dao
interface TrashDao {
    @Query("SELECT * FROM trash_entries ORDER BY deletedAtMs DESC")
    fun observeTrash(): Flow<List<TrashEntryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTrash(entry: TrashEntryEntity)

    @Query("DELETE FROM trash_entries WHERE trashFilePath = :trashPath")
    suspend fun removeTrashEntry(trashPath: String)

    @Query("DELETE FROM trash_entries")
    suspend fun clearAll()
}

@Database(
    entities = [
        CustomOrderEntity::class,
        PinnedFolderEntity::class,
        TrashEntryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class PocoFilesDatabase : RoomDatabase() {
    abstract fun customOrderDao(): CustomOrderDao
    abstract fun pinnedFolderDao(): PinnedFolderDao
    abstract fun trashDao(): TrashDao

    companion object {
        @Volatile
        private var INSTANCE: PocoFilesDatabase? = null

        fun getInstance(context: Context): PocoFilesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PocoFilesDatabase::class.java,
                    "pocofiles_room.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
