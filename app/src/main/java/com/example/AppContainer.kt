package com.example

import android.content.Context
import com.example.data.local.JimakuDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.AudioExtractor
import com.example.data.remote.GeminiTranscriptionService
import com.example.data.remote.OnDeviceTranslationService
import com.example.data.remote.TranslationService
import com.example.data.repository.TranscriptionRepository

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    private val database: JimakuDatabase by lazy {
        JimakuDatabase.getInstance(appContext)
    }

    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(appContext)
    }

    private val audioExtractor: AudioExtractor by lazy {
        AudioExtractor(appContext)
    }

    private val geminiTranscriptionService: GeminiTranscriptionService by lazy {
        GeminiTranscriptionService()
    }

    private val translationService: TranslationService by lazy {
        TranslationService()
    }

    val onDeviceTranslationService: OnDeviceTranslationService by lazy {
        OnDeviceTranslationService()
    }

    val transcriptionRepository: TranscriptionRepository by lazy {
        TranscriptionRepository(
            context = appContext,
            dao = database.jimakuDao(),
            audioExtractor = audioExtractor,
            transcriptionService = geminiTranscriptionService,
            translationService = translationService,
            onDeviceTranslationService = onDeviceTranslationService
        )
    }
}
