package com.veylco.chatmate.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.veylco.chatmate.security.CryptoManager
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

@Database(
    entities = [MessageEntity::class],
    version = 1,
    exportSchema = true
)
abstract class ChatMateDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao

    companion object {
        private const val DB_NAME = "chatmate_encrypted.db"

        @Volatile
        private var instance: ChatMateDatabase? = null

        fun getInstance(context: Context, cryptoManager: CryptoManager): ChatMateDatabase {
            return instance ?: synchronized(this) {
                instance ?: buildDatabase(context.applicationContext, cryptoManager).also {
                    instance = it
                }
            }
        }

        private fun buildDatabase(context: Context, cryptoManager: CryptoManager): ChatMateDatabase {
            System.loadLibrary("sqlcipher")
            val passphrase = cryptoManager.getOrCreateDatabasePassphrase()
            val factory = SupportOpenHelperFactory(passphrase)
            return Room.databaseBuilder(
                context,
                ChatMateDatabase::class.java,
                DB_NAME
            )
                .openHelperFactory(factory)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
        }
    }
}
