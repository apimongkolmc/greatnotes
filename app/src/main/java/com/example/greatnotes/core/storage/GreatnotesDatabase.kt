package com.example.greatnotes.core.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    FolderEntity::class,
    DocumentEntity::class,
    PageEntity::class,
    OutlineItemEntity::class,
    TemplateEntity::class,
    DocumentSearchFts::class,
    ElementCollectionEntity::class,
    ElementItemEntity::class,
    AudioRecordingEntity::class,
    StudyDeckEntity::class,
    FlashcardEntity::class,
  ],
  version = 3,
  exportSchema = false,
)
abstract class GreatnotesDatabase : RoomDatabase() {
  abstract fun folderDao(): FolderDao
  abstract fun documentDao(): DocumentDao
  abstract fun pageDao(): PageDao
  abstract fun outlineDao(): OutlineDao
  abstract fun templateDao(): TemplateDao
  abstract fun searchDao(): SearchDao
  abstract fun elementDao(): ElementDao
  abstract fun audioDao(): AudioDao
  abstract fun studyDao(): StudyDao

  companion object {
    const val DB_NAME = "greatnotes_local.db"

    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `element_collections` (
            `id` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            `isBuiltIn` INTEGER NOT NULL,
            `sortOrder` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`)
          )
          """.trimIndent(),
        )
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `element_items` (
            `id` TEXT NOT NULL,
            `collectionId` TEXT NOT NULL,
            `name` TEXT NOT NULL,
            `payloadFilePath` TEXT NOT NULL,
            `isBuiltIn` INTEGER NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`collectionId`) REFERENCES `element_collections`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_element_items_collectionId` ON `element_items` (`collectionId`)")
      }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `audio_recordings` (
            `id` TEXT NOT NULL,
            `documentId` TEXT NOT NULL,
            `pageId` TEXT,
            `title` TEXT NOT NULL,
            `relativeFilePath` TEXT NOT NULL,
            `durationMs` INTEGER NOT NULL,
            `bookmarksJson` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_recordings_documentId` ON `audio_recordings` (`documentId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_audio_recordings_createdAt` ON `audio_recordings` (`createdAt`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `study_decks` (
            `id` TEXT NOT NULL,
            `documentId` TEXT,
            `title` TEXT NOT NULL,
            `description` TEXT NOT NULL,
            `createdAt` INTEGER NOT NULL,
            `updatedAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`documentId`) REFERENCES `documents`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_decks_documentId` ON `study_decks` (`documentId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_study_decks_updatedAt` ON `study_decks` (`updatedAt`)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS `flashcards` (
            `id` TEXT NOT NULL,
            `deckId` TEXT NOT NULL,
            `pageId` TEXT,
            `front` TEXT NOT NULL,
            `back` TEXT NOT NULL,
            `hint` TEXT NOT NULL,
            `repetition` INTEGER NOT NULL,
            `intervalDays` INTEGER NOT NULL,
            `easeFactor` REAL NOT NULL,
            `nextReviewAtMs` INTEGER NOT NULL,
            `lastReviewedAtMs` INTEGER,
            `createdAt` INTEGER NOT NULL,
            PRIMARY KEY(`id`),
            FOREIGN KEY(`deckId`) REFERENCES `study_decks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent(),
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcards_deckId` ON `flashcards` (`deckId`)")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_flashcards_nextReviewAtMs` ON `flashcards` (`nextReviewAtMs`)")
      }
    }

    @Volatile
    private var INSTANCE: GreatnotesDatabase? = null

    fun getInstance(context: Context): GreatnotesDatabase =
      INSTANCE ?: synchronized(this) {
        INSTANCE ?: Room.databaseBuilder(
          context.applicationContext,
          GreatnotesDatabase::class.java,
          DB_NAME,
        )
          .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
          .build()
          .also { INSTANCE = it }
      }
  }
}
