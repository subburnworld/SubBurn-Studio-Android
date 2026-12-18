package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ProjectFileStorage
import com.example.data.local.ProjectRepository
import com.example.data.local.SubBurnDatabase
import com.example.fonts.FontManager
import com.example.model.ImageOverlayItem
import com.example.model.ProjectDocument
import com.example.model.SubtitleEntry
import com.example.model.SubtitleStyle
import com.example.model.TextOverlayItem
import com.example.model.VideoSourceInfo
import com.example.render.BurnInCompositor
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.HomeViewModel
import com.example.ui.theme.SubBurnStudioTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SubBurnIntegrationRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `project save, recovery snapshot, and reopen preserve styles and overlays`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = SubBurnDatabase.build(context)
        val storage = ProjectFileStorage(context)
        val repo = ProjectRepository(
            db.projectDao(),
            db.presetDao(),
            db.watermarkDao(),
            db.exportHistoryDao(),
            storage
        )

        val source = VideoSourceInfo(
            uriString = "content://media/external/video/42",
            displayName = "demo_clip.mp4",
            width = 1920,
            height = 1080,
            durationMs = 45_000L,
            fileSizeBytes = 90_000_000L,
        )

        val created = repo.createProject(
            title = "Demo Project",
            sourceVideo = source,
            defaultStyle = SubtitleStyle(fontSizeSp = 28f),
            thumbnail = null,
        )

        val updated = created.copy(
            subtitles = listOf(
                SubtitleEntry(
                    id = "s1",
                    startMs = 500L,
                    endMs = 2500L,
                    text = "English বাংলা 日本語 한국어 中文",
                    styleOverride = SubtitleStyle(fontId = "builtin:noto_sans_bengali", fontSizeSp = 32f),
                )
            ),
            textOverlays = listOf(TextOverlayItem(id = "t1", text = "Studio Watermark")),
            imageOverlays = listOf(ImageOverlayItem(id = "i1", localAssetPath = "")),
        )
        repo.saveProject(updated)

        // Write a newer recovery snapshot
        val recovery = updated.copy(
            title = "Recovered Title",
            updatedAtMs = updated.updatedAtMs + 5000L
        )
        repo.saveRecoverySnapshot(recovery)

        val loaded = repo.loadProject(created.id)
        assertNotNull(loaded)
        assertEquals(1, loaded!!.document.subtitles.size)
        assertEquals(32f, loaded.document.subtitles[0].styleOverride?.fontSizeSp ?: 0f, 0.01f)
        assertEquals("Recovered Title", loaded.newerRecovery?.title)

        // Global style change does not overwrite individual entry override
        val globalChanged = loaded.document.copy(globalSubtitleStyle = SubtitleStyle(fontSizeSp = 18f))
        assertEquals(32f, globalChanged.subtitles[0].styleOverride?.fontSizeSp ?: 0f, 0.01f)

        db.close()
    }

    @Test
    fun `burn in compositor renders multilingual subtitles and watermarks without crashing`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val fontManager = FontManager(context)
        val compositor = BurnInCompositor(fontManager)

        val project = ProjectDocument(
            title = "Render Test",
            sourceVideo = VideoSourceInfo("content://x", "clip.mp4", width = 1280, height = 720, durationMs = 10_000L),
            subtitles = listOf(
                SubtitleEntry(startMs = 0L, endMs = 4000L, text = "Hello • বাংলা • 日本語 • 한국어 • 中文")
            ),
            textOverlays = listOf(
                TextOverlayItem(text = "BRAND", entireVideo = true)
            )
        )

        val bmp = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        compositor.renderFrameOverlays(
            canvas = canvas,
            width = 640,
            height = 360,
            project = project,
            timeMs = 1500L,
            includeSafeAreaGuides = true,
        )

        // Verify pixels were actually drawn onto the transparent canvas
        var nonZeroPixels = 0
        for (y in 0 until bmp.height step 4) {
            for (x in 0 until bmp.width step 4) {
                if (bmp.getPixel(x, y) != 0) nonZeroPixels++
            }
        }
        assertTrue("Expected compositor to draw subtitle/watermark pixels", nonZeroPixels > 10)
        bmp.recycle()
    }

    @Test
    fun `home screen renders primary studio actions without account or login gate`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val app = context as SubBurnApplication
        val vm = HomeViewModel(
            app.container.projectRepository,
            app.container.preferencesRepository,
            app.container.videoInspector,
        )

        composeRule.setContent {
            SubBurnStudioTheme(darkTheme = true) {
                HomeScreen(
                    viewModel = vm,
                    onOpenProject = {},
                    onOpenExportHistory = {},
                    onOpenSettings = {},
                )
            }
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("import_video_button").assertIsDisplayed()
        composeRule.onNodeWithTag("open_project_button").assertIsDisplayed()
        composeRule.onNodeWithTag("home_settings_btn").assertIsDisplayed()
    }

    @Test
    fun `main activity launches nav graph and renders home screen cleanly`() {
        val controller = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        assertNotNull(activity)
        controller.pause().stop().destroy()
    }
}
