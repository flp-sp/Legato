package dev.legato.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [PlaylistEntity::class, TrackEntity::class, SyncStateEntity::class],
    version = 2,
    exportSchema = false
)
abstract class LegatoDatabase : RoomDatabase() {
    abstract fun dao(): LegatoDao

    companion object {
        @Volatile private var INSTANCE: LegatoDatabase? = null

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN originalFilename TEXT NOT NULL DEFAULT ''")
            }
        }

        fun get(context: Context): LegatoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LegatoDatabase::class.java,
                    "legato.db"
                ).addMigrations(MIGRATION_1_2)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
