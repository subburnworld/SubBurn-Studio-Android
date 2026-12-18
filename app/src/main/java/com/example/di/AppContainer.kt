package com.example.di

import android.content.Context
import com.example.data.local.PreferencesRepository
import com.example.data.local.ProjectFileStorage
import com.example.data.local.ProjectRepository
import com.example.data.local.SubBurnDatabase
import com.example.export.ExportCoordinator
import com.example.export.VideoExportEngine
import com.example.fonts.FontManager
import com.example.media.VideoInspector
import com.example.media.WaveformExtractor
import com.example.render.BurnInCompositor

class AppContainer(private val appContext: Context) {

    val database: SubBurnDatabase by lazy {
        SubBurnDatabase.build(appContext)
    }

    val fileStorage: ProjectFileStorage by lazy {
        ProjectFileStorage(appContext)
    }

    val preferencesRepository: PreferencesRepository by lazy {
        PreferencesRepository(appContext)
    }

    val projectRepository: ProjectRepository by lazy {
        ProjectRepository(
            projectDao = database.projectDao(),
            presetDao = database.presetDao(),
            watermarkDao = database.watermarkDao(),
            exportHistoryDao = database.exportHistoryDao(),
            fileStorage = fileStorage,
        )
    }

    val fontManager: FontManager by lazy {
        FontManager(appContext)
    }

    val videoInspector: VideoInspector by lazy {
        VideoInspector(appContext)
    }

    val waveformExtractor: WaveformExtractor by lazy {
        WaveformExtractor(appContext)
    }

    val compositor: BurnInCompositor by lazy {
        BurnInCompositor(fontManager)
    }

    val videoExportEngine: VideoExportEngine by lazy {
        VideoExportEngine(appContext, compositor)
    }

    val exportCoordinator: ExportCoordinator by lazy {
        ExportCoordinator(appContext, videoExportEngine, projectRepository)
    }
}
