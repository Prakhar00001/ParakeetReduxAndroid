package com.parakeetredux.asr

import android.app.Application
import com.parakeetredux.asr.audio.AudioConverter
import com.parakeetredux.asr.audio.AudioRecorder
import com.parakeetredux.asr.data.AppDatabase
import com.parakeetredux.asr.data.SettingsRepository
import com.parakeetredux.asr.inference.ModelManager
import com.parakeetredux.asr.inference.ParakeetEngine
import com.parakeetredux.asr.inference.TranscriptionRepository
import java.io.File

class AppContainer(application: Application) {
    val database: AppDatabase = AppDatabase.getInstance(application)
    val transcriptDao = database.transcriptDao()
    val settingsRepository = SettingsRepository(application)
    val modelManager = ModelManager(application)
    val parakeetEngine = ParakeetEngine()
    val audioConverter = AudioConverter(application)
    val audioRecorder = AudioRecorder(File(application.filesDir, "recordings"))
    val transcriptionRepository = TranscriptionRepository(
        context = application,
        engine = parakeetEngine,
        modelManager = modelManager,
        transcriptDao = transcriptDao,
        settingsRepository = settingsRepository
    )
}

class ParakeetApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
