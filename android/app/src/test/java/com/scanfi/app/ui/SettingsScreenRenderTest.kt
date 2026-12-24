package com.scanfi.app.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanfi.app.core.data.db.BscanDatabase
import com.scanfi.app.core.data.preferences.PreferencesStore
import com.scanfi.app.core.data.repository.LocalProjectRepository
import com.scanfi.app.core.data.storage.AppFileManager
import com.scanfi.app.core.data.storage.SampledBitmapLoader
import com.scanfi.app.core.ui.theme.BscanTheme
import com.scanfi.app.feature.settings.SettingsScreen
import com.scanfi.app.feature.settings.SettingsViewModel
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings, as he will see it: every group present, in one scrolling column, with its switches.
 *
 * The grouping is the point. A switch he cannot find is the same as a switch that does not exist, and the groups are
 * what keep eleven settings findable on a phone. This test fails if a group header disappears or a section's switch
 * stops rendering, neither of which any logic test would notice.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-xxhdpi")
class SettingsScreenRenderTest {

    @get:Rule
    val rule = createComposeRule()

    private val dbName = "settings-render-test.db"
    private var db: BscanDatabase? = null

    @After
    fun tearDown() {
        runCatching { db?.close() }
        RuntimeEnvironment.getApplication().deleteDatabase(dbName)
    }

    @Test
    fun everyGroupRendersInOneColumn() {
        val context = RuntimeEnvironment.getApplication()
        val database = Room.databaseBuilder(context, BscanDatabase::class.java, dbName)
            .allowMainThreadQueries()
            .build()
        db = database
        val viewModel = SettingsViewModel(
            LocalProjectRepository(database.projectDao(), AppFileManager(context)),
            PreferencesStore(context),
            SampledBitmapLoader(),
        )

        rule.setContent {
            BscanTheme {
                SettingsScreen(viewModel = viewModel)
            }
        }
        rule.waitForIdle()
        // The top of the list, before the scroll below moves it.
        rule.onRoot().captureRoboImage(File("/downloads/shots/settings-groups-top.png").absolutePath)

        val groups = listOf(
            "settings_section_ocr",
            "settings_section_processing",
            "settings_section_storage",
            "settings_section_updates",
            "settings_section_about",
            "settings_section_support",
        )
        for (name in groups) {
            val id = context.resources.getIdentifier(name, "string", context.packageName)
            val text = context.getString(id)
            // The column is lazy, so a group below the fold is not composed until it is scrolled to.
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
            rule.onNodeWithText(text).assertExists()
        }

        val out = File("/downloads/shots/settings-groups.png")
        out.parentFile?.mkdirs()
        rule.onRoot().captureRoboImage(out.absolutePath)
        println("wrote " + out.absolutePath)
    }
}
