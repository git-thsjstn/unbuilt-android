package app.unbuilt.ui

import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import app.unbuilt.ai.Stage
import app.unbuilt.data.Project
import app.unbuilt.data.db.Origin
import app.unbuilt.data.db.ProjectEntity
import app.unbuilt.data.secure.SecretKind
import app.unbuilt.data.settings.Accent
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.data.settings.ThemeMode
import app.unbuilt.drawing.DrawingStyle
import app.unbuilt.drawing.SheetComposer
import app.unbuilt.drawing.SheetOptions
import app.unbuilt.model.Samples
import app.unbuilt.model.Teardown
import app.unbuilt.model.TeardownJson
import app.unbuilt.render.SheetRenderer
import app.unbuilt.sync.SyncStatus
import app.unbuilt.ui.account.AccountActions
import app.unbuilt.ui.account.AccountScreen
import app.unbuilt.ui.account.AccountUi
import app.unbuilt.ui.capture.AnalyzeActions
import app.unbuilt.ui.capture.AnalyzeScreen
import app.unbuilt.ui.capture.AnalyzeUi
import app.unbuilt.ui.project.ExportSheet
import app.unbuilt.ui.project.ExportStatus
import app.unbuilt.ui.project.ProjectActions
import app.unbuilt.ui.project.ProjectScreen
import app.unbuilt.ui.project.ProjectScreenState
import app.unbuilt.ui.project.ProjectTab
import app.unbuilt.ui.project.ProjectUi
import app.unbuilt.ui.project.SheetSet
import app.unbuilt.ui.remix.ArtState
import app.unbuilt.ui.remix.ConceptState
import app.unbuilt.ui.remix.RemixActions
import app.unbuilt.ui.remix.RemixScreen
import app.unbuilt.ui.remix.RemixScreenState
import app.unbuilt.ui.remix.RemixTab
import app.unbuilt.ui.settings.KeyUiState
import app.unbuilt.ui.settings.SettingsActions
import app.unbuilt.ui.settings.SettingsScreen
import app.unbuilt.ui.settings.SettingsUiState
import app.unbuilt.ui.theme.UnbuiltTheme
import app.unbuilt.ui.workspace.SyncBadge
import app.unbuilt.ui.workspace.WorkspaceActions
import app.unbuilt.ui.workspace.WorkspaceScreen
import app.unbuilt.ui.workspace.WorkspaceState
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the main screens with sample data in light and dark themes and two
 * accents. Output goes to app/build/screenshots. Camera, 3D and AR need a device.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi", application = Application::class)
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val light = AppSettings(themeMode = ThemeMode.LIGHT, accent = Accent.COBALT, customSeed = Accent.COBALT.seed)
    private val dark = AppSettings(themeMode = ThemeMode.DARK, accent = Accent.EMBER, customSeed = Accent.EMBER.seed)
    private val amoled = AppSettings(themeMode = ThemeMode.AMOLED, accent = Accent.VIRIDIAN, customSeed = Accent.VIRIDIAN.seed)

    private fun project(t: Teardown, origin: Origin = Origin.SAMPLE, style: String = "technical", theme: String? = null) = Project(
        ProjectEntity(
            id = "sample-" + t.subject.name.lowercase().replace(Regex("[^a-z0-9]+"), "-"), title = t.subject.name,
            category = t.subject.category.name, specJson = TeardownJson.encode(t), origin = origin.name,
            styleId = style, remixTheme = theme, createdAt = 1, updatedAt = 1, dirty = false,
        ),
        t,
    )

    private fun sheets(p: Project): SheetSet {
        val c = SheetComposer(p.teardown, SheetOptions(drawingNumber = "UB-SAMPLE", date = "2026-12-18", author = "Unbuilt"))
        return SheetSet(c, c.all(), DrawingStyle.byId(p.entity.styleId))
    }

    private fun shot(name: String, settings: AppSettings, content: @Composable () -> Unit) {
        compose.setContent {
            UnbuiltTheme(settings) { Surface(color = MaterialTheme.colorScheme.background) { content() } }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("build/screenshots/$name.png")
    }

    private val all = Samples.all.map { project(it) }

    @Test fun workspace_light() = shot("01_workspace_light_cobalt", light) {
        WorkspaceScreen(WorkspaceState(projects = all, sync = SyncBadge.SYNCED, hasClaudeKey = true), WorkspaceActions())
    }

    @Test fun workspace_dark() = shot("02_workspace_dark_ember", dark) {
        WorkspaceScreen(WorkspaceState(projects = all, sync = SyncBadge.LOCAL_ONLY, hasClaudeKey = false), WorkspaceActions())
    }

    @Test fun overlay_light() {
        val p = project(Samples.watch)
        shot("03_project_overlay_light", light) {
            ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.OVERLAY), sheets(p), null, light, enable3d = false), ProjectActions())
        }
    }

    @Test fun diagram_dark() {
        val p = project(Samples.scooter, style = "blueprint")
        shot("04_project_diagram_dark_blueprint", dark) {
            ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.DIAGRAM, sheetIndex = 0), sheets(p), null, dark, enable3d = false), ProjectActions())
        }
    }

    @Test fun exploded_light() {
        val p = project(Samples.watch, style = "patent")
        shot("05_project_exploded_light_patent", light) {
            ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.DIAGRAM, sheetIndex = 1), sheets(p), null, light, enable3d = false), ProjectActions())
        }
    }

    @Test fun flow_amoled() {
        val p = project(Samples.honeybee, style = "neon")
        shot("06_project_systems_amoled_neon", amoled) {
            ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.DIAGRAM, sheetIndex = 2), sheets(p), null, amoled, enable3d = false), ProjectActions())
        }
    }

    @Test fun parts_dark() {
        val p = project(Samples.sunflower)
        shot("07_project_parts_dark", dark) {
            ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.PARTS, selected = p.teardown.parts[1].id), sheets(p), null, dark, enable3d = false), ProjectActions())
        }
    }

    @Test fun export_sheet() {
        val p = project(Samples.watch)
        val s = sheets(p)
        compose.setContent {
            UnbuiltTheme(light) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    ProjectScreen(ProjectScreenState(p, ProjectUi(tab = ProjectTab.DIAGRAM), s, null, light, enable3d = false), ProjectActions())
                    ExportSheet(s.sheets, 0, "technical", 0.6, ExportStatus.Idle, { _, _ -> }, {})
                }
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("build/screenshots/08_export_sheet_light.png")
    }

    @Test fun remix_styles() {
        val p = project(Samples.watch)
        val sheet = SheetComposer(p.teardown).all()[1]
        val previews = DrawingStyle.ALL.associate { it.id to SheetRenderer(it).toBitmap(sheet, 480) }
        shot("09_remix_styles_dark", dark) {
            RemixScreen(
                RemixScreenState(p, RemixTab.STYLES, previews, setOf(SecretKind.ANTHROPIC), ConceptState.Idle, ArtState.Idle, null, emptyList()),
                remixActions(),
            )
        }
    }

    @Test fun remix_concept() {
        val p = project(Samples.scooter)
        val variant = project(Samples.scooter.copy(subject = Samples.scooter.subject.copy(name = "Clockwork courier")), Origin.REMIX, theme = "Steampunk")
        shot("10_remix_concept_light", light) {
            RemixScreen(
                RemixScreenState(
                    p, RemixTab.CONCEPT, emptyMap(), setOf(SecretKind.ANTHROPIC),
                    ConceptState.Working(app.unbuilt.ui.remix.THEMES.first().prompt, "Brass steam scooter", 9),
                    ArtState.Idle, null, listOf(variant),
                ),
                remixActions(),
            )
        }
    }

    @Test fun settings_light() = shot("11_settings_light", light) {
        SettingsScreen(
            SettingsUiState(light, mapOf(SecretKind.ANTHROPIC to KeyUiState(present = true, masked = "sk-ant-…4f2a", ok = true, result = "Key works"))),
            SettingsActions(),
        )
    }

    @Test fun analyze_dark() = shot("12_analyze_dark", dark) {
        AnalyzeScreen(AnalyzeUi(stage = Stage.PARTS, subject = "Mechanical wristwatch", parts = 11, modelLabel = "Opus 5.5 · Detailed"), AnalyzeActions({}, {}, {}, {}))
    }

    @Test fun account_light() = shot("13_account_light", light) {
        AccountScreen(AccountUi(configured = true, googleAvailable = true, status = SyncStatus.SignedOut), AccountActions({}, {}, null))
    }

    private fun remixActions() = RemixActions({}, {}, {}, {}, {}, { _, _, _, _ -> }, {}, {}, {}, {}, {}, {})
}
