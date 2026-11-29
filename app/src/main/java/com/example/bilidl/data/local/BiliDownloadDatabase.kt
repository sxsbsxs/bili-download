package com.example.bilidl.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.bilidl.data.local.dao.DownloadResourceDao
import com.example.bilidl.data.local.dao.DownloadTaskDao
import com.example.bilidl.data.local.dao.DownloadTaskEventDao
import com.example.bilidl.data.local.entity.DownloadResourceEntity
import com.example.bilidl.data.local.entity.DownloadTaskEntity
import com.example.bilidl.data.local.entity.DownloadTaskEventEntity

@Database(
    entities = [
        DownloadTaskEntity::class,
        DownloadResourceEntity::class,
        DownloadTaskEventEntity::class
    ],
    version = 4,
    exportSchema = true
)
abstract class BiliDownloadDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun downloadResourceDao(): DownloadResourceDao
    abstract fun downloadTaskEventDao(): DownloadTaskEventDao

    companion object {
        /**
         * The feature branches briefly shipped two different schema-v2 layouts:
         * main had downloadFolder, while the UI branch had downloadCover.
         * Check actual columns before altering so either installation can upgrade.
         */
        private fun hasColumn(database: SupportSQLiteDatabase, columnName: String): Boolean {
            var found = false
            database.query("PRAGMA table_info(download_tasks)").use { cursor ->
                val nameIndex = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIndex) == columnName) {
                        found = true
                        break
                    }
                }
            }
            return found
        }

        private fun ensureColumn(
            database: SupportSQLiteDatabase,
            columnName: String,
            alterSql: String
        ) {
            if (!hasColumn(database, columnName)) {
                database.execSQL(alterSql)
            }
        }

        private val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(database: SupportSQLiteDatabase) {
                ensureColumn(
                    database,
                    "downloadFolder",
                    "ALTER TABLE download_tasks ADD COLUMN downloadFolder TEXT NOT NULL DEFAULT 'BiliDl'"
                )
                ensureColumn(
                    database,
                    "downloadCover",
                    "ALTER TABLE download_tasks ADD COLUMN downloadCover INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        private val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(database: SupportSQLiteDatabase) {
                // Add whichever of the two v2-branch-specific columns is missing.
                ensureColumn(
                    database,
                    "downloadFolder",
                    "ALTER TABLE download_tasks ADD COLUMN downloadFolder TEXT NOT NULL DEFAULT 'BiliDl'"
                )
                ensureColumn(
                    database,
                    "downloadCover",
                    "ALTER TABLE download_tasks ADD COLUMN downloadCover INTEGER NOT NULL DEFAULT 0"
                )
                ensureColumn(
                    database,
                    "videoStreamChoice",
                    "ALTER TABLE download_tasks ADD COLUMN videoStreamChoice TEXT"
                )
                ensureColumn(
                    database,
                    "audioStreamChoice",
                    "ALTER TABLE download_tasks ADD COLUMN audioStreamChoice TEXT"
                )
            }
        }

        private val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(database: SupportSQLiteDatabase) {
                ensureColumn(
                    database,
                    "includeAudio",
                    "ALTER TABLE download_tasks ADD COLUMN includeAudio INTEGER NOT NULL DEFAULT 1"
                )
            }
        }

        @Volatile
        private var instance: BiliDownloadDatabase? = null

        fun getInstance(context: Context): BiliDownloadDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    BiliDownloadDatabase::class.java,
                    "bili_download.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .build()
                    .also { instance = it }
            }
    }
}
