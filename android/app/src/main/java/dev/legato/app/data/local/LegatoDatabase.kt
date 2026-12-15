package dev.legato.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [PlaylistEntity::class, TrackEntity::class, SyncStateEntity::class],
    version = 1,
    exportSchema = false
)
abstract class LegatoDatabase : RoomDatabase() {
    abstract fun dao(): LegatoDao

    companion object {
        @Volatile private var INSTANCE: LegatoDatabase? = null

        fun get(context: Context): LegatoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LegatoDatabase::class.java,
                    "legato.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
