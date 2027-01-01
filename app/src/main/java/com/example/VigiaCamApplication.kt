package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.VideoRepository
import com.example.data.storage.StorageManager
import com.example.sensors.AccelerometerMonitor

class VigiaCamApplication : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var storageManager: StorageManager
        private set

    lateinit var videoRepository: VideoRepository
        private set

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var accelerometerMonitor: AccelerometerMonitor
        private set

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        storageManager = StorageManager(this)
        videoRepository = VideoRepository(database.videoClipDao(), storageManager)
        settingsRepository = SettingsRepository(this)
        accelerometerMonitor = AccelerometerMonitor(this)
    }
}
