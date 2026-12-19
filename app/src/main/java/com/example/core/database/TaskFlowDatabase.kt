package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        WorkspaceEntity::class,
        ProjectEntity::class,
        TaskEntity::class,
        ConversationEntity::class,
        MessageEntity::class,
        NotificationEntity::class,
        PendingSyncOpEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class TaskFlowDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao
    abstract fun projectDao(): ProjectDao
    abstract fun taskDao(): TaskDao
    abstract fun chatDao(): ChatDao
    abstract fun notificationDao(): NotificationDao
    abstract fun pendingSyncOpDao(): PendingSyncOpDao

    companion object {
        fun build(context: Context): TaskFlowDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                TaskFlowDatabase::class.java,
                "taskflow_local.db",
            ).fallbackToDestructiveMigration(true).build()
    }
}
