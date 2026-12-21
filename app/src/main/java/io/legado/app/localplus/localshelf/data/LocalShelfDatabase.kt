package io.legado.app.localplus.localshelf.data

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import splitties.init.appCtx

/**
 * 本地书库索引库。
 *
 * 刻意与主库 `legado.db` 分开：本地索引是设备相关、可重建的缓存，不参与现有备份，
 * 也不触发主库第 138 次迁移。索引库结构变化时允许重建。
 */
@Database(
    entities = [LocalShelfEntry::class, LocalShelfScanQueueEntry::class],
    version = 3,
    exportSchema = false,
)
abstract class LocalShelfDatabase : RoomDatabase() {

    abstract fun entryDao(): LocalShelfEntryDao

    abstract fun scanQueueDao(): LocalShelfScanQueueDao

    companion object {
        const val DATABASE_NAME = "local_shelf.db"

        @Volatile
        private var instance: LocalShelfDatabase? = null

        fun get(): LocalShelfDatabase {
            return instance ?: synchronized(this) {
                instance ?: build().also { instance = it }
            }
        }

        private fun build(): LocalShelfDatabase =
            Room.databaseBuilder(appCtx, LocalShelfDatabase::class.java, DATABASE_NAME)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
