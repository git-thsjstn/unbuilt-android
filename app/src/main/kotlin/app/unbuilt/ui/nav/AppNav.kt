package app.unbuilt.ui.nav

import android.content.Intent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.padding
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.unbuilt.ar.ArSupport
import app.unbuilt.ui.project.ExportStatus
import app.unbuilt.ui.project.ProjectActions
import app.unbuilt.ui.project.ProjectScreen
import app.unbuilt.ui.project.ProjectScreenState
import app.unbuilt.ui.project.ProjectViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.unbuilt.AppContainer
import android.net.Uri
import androidx.core.content.IntentCompat
import app.unbuilt.ui.capture.AnalyzeActions
import app.unbuilt.ui.capture.AnalyzeScreen
import app.unbuilt.ui.capture.AnalyzeViewModel
import app.unbuilt.ui.capture.CaptureActions
import app.unbuilt.ui.capture.CaptureScreen
import app.unbuilt.ui.capture.Captures
import app.unbuilt.ui.ar.ArActions
import app.unbuilt.ui.ar.ArMode
import app.unbuilt.ui.ar.ArScreen
import app.unbuilt.data.settings.AppSettings
import app.unbuilt.model.TeardownValidator
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableSharedFlow
import app.unbuilt.ui.account.AccountActions
import app.unbuilt.ui.account.AccountScreen
import app.unbuilt.ui.account.AccountViewModel
import app.unbuilt.ui.remix.RemixActions
import app.unbuilt.ui.remix.RemixScreen
import app.unbuilt.ui.remix.RemixScreenState
import app.unbuilt.ui.remix.RemixViewModel
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import app.unbuilt.ui.settings.SettingsActions
import app.unbuilt.ui.settings.SettingsScreen
import app.unbuilt.ui.settings.SettingsViewModel
import app.unbuilt.ui.theme.LocalReduceMotion
import app.unbuilt.ui.workspace.WorkspaceActions
import app.unbuilt.ui.workspace.WorkspaceScreen
import app.unbuilt.ui.workspace.WorkspaceViewModel
import kotlinx.coroutines.flow.MutableStateFlow

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer") }

/** Saved-state key the AR measure screen writes its envelope to. */
const val MEASURED_KEY = "measured_envelope"

@Composable
fun AppNav(intents: MutableStateFlow<Intent?>) {
    val nav = rememberNavController()
    val reduce = LocalReduceMotion.current
    val container = LocalContainer.current

    fun enter(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        if (reduce) fadeIn(tween(90)) else slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(320)) + fadeIn(tween(220))
    }
    fun exit(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (reduce) fadeOut(tween(90)) else fadeOut(tween(180))
    }
    fun popEnter(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = { fadeIn(tween(if (reduce) 90 else 220)) }
    fun popExit(): AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        if (reduce) fadeOut(tween(90)) else slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) + fadeOut(tween(200))
    }

    // Images shared from other apps go straight to analysis; sign-in links finish signing in.
    val context = LocalContext.current
    val deeplinkErrors = remember { MutableSharedFlow<Throwable>(extraBufferCapacity = 1) }
    LaunchedEffect(Unit) {
        intents.collect { i ->
            if (i != null && container.cloud.handleDeeplink(i) { deeplinkErrors.tryEmit(it) }) {
                intents.value = null
                nav.navigate(Routes.Account) { launchSingleTop = true }
            } else if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true) {
                intents.value = null
                val uri = IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java) ?: return@collect
                runCatching { Captures.copyFrom(context, uri) }
                    .onSuccess { nav.navigate(Routes.Analyze(it.absolutePath)) }
            }
        }
    }

    NavHost(
        navController = nav, startDestination = Routes.Workspace,
        enterTransition = enter(), exitTransition = exit(), popEnterTransition = popEnter(), popExitTransition = popExit(),
    ) {
        composable<Routes.Workspace> {
            val vm = viewModel { WorkspaceViewModel(container) }
            val state by vm.state.collectAsStateWithLifecycle()
            WorkspaceScreen(
                state,
                WorkspaceActions(
                    onQuery = vm::setQuery, onCategory = vm::setCategory,
                    onOpen = { nav.navigate(Routes.Project(it)) },
                    onScan = { nav.navigate(Routes.Capture()) },
                    onSettings = { nav.navigate(Routes.Settings) },
                    onAccount = { nav.navigate(Routes.Account) },
                    onFavorite = { vm.favorite(it) }, onDuplicate = { vm.duplicate(it) },
                    onRename = { id, t -> vm.rename(id, t) }, onDelete = { vm.delete(it) },
                    loadThumb = vm::thumb,
                ),
            )
        }
        composable<Routes.Project> { entry ->
            val r = entry.toRoute<Routes.Project>()
            val vm = viewModel(key = "project-${r.id}") { ProjectViewModel(container, r.id, r.tab) }
            val context = LocalContext.current
            val project by vm.project.collectAsStateWithLifecycle()
            val ui by vm.ui.collectAsStateWithLifecycle()
            val sheets by vm.sheets.collectAsStateWithLifecycle()
            val photo by vm.photo.collectAsStateWithLifecycle()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val export by vm.exportStatus.collectAsStateWithLifecycle()
            val arSupported = remember { ArSupport.isSupported(context) }
            var pendingSave by remember { mutableStateOf<app.unbuilt.export.ExportResult?>(null) }
            val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
                val res = pendingSave
                if (uri != null && res != null) vm.saveExport(res, uri) else vm.clearExport()
                pendingSave = null
            }
            LaunchedEffect(export) {
                val e = export
                if (e is ExportStatus.Ready) {
                    if (e.share) { context.startActivity(vm.shareIntent(e.result)); vm.clearExport() }
                    else { pendingSave = e.result; saver.launch(e.result.displayName) }
                }
            }
            ProjectScreen(
                ProjectScreenState(project, ui, sheets, photo, settings, export, arSupported),
                ProjectActions(
                    vm = vm,
                    onBack = { nav.popBackStack() },
                    onRemix = { nav.navigate(Routes.Remix(r.id)) },
                    onAr = { measure -> nav.navigate(Routes.Ar(r.id, measure)) },
                    onRescan = {
                        val p = project ?: return@ProjectActions
                        val f = container.projects.file(p.id, p.entity.photoFile) ?: return@ProjectActions
                        nav.navigate(Routes.Analyze(f.absolutePath, replaceId = p.id))
                    },
                    onExport = { req, share -> vm.export(req, share) },
                    onExportDismiss = { if (export !is ExportStatus.Working) vm.clearExport() },
                ),
            )
        }
        composable<Routes.Capture> { entry ->
            val r = entry.toRoute<Routes.Capture>()
            val context = LocalContext.current
            val arSupported = remember { ArSupport.isSupported(context) }
            // The AR measure screen hands its result back through the saved state.
            val measured by entry.savedStateHandle.getStateFlow(MEASURED_KEY, r.measuredEnvelope).collectAsStateWithLifecycle()
            CaptureScreen(
                measured = EnvelopeArg.decode(measured),
                arSupported = arSupported,
                actions = CaptureActions(
                    onBack = { nav.popBackStack() },
                    onCaptured = { file, hint -> nav.navigate(Routes.Analyze(file.absolutePath, hint, measured)) },
                    onMeasure = { nav.navigate(Routes.Ar(null, measureOnly = true)) },
                    onClearMeasure = { entry.savedStateHandle[MEASURED_KEY] = null },
                ),
            )
        }
        composable<Routes.Analyze> { entry ->
            val r = entry.toRoute<Routes.Analyze>()
            val vm = viewModel(key = "analyze-${r.imagePath}-${r.replaceId}") {
                AnalyzeViewModel(container, r.imagePath, r.hint, EnvelopeArg.decode(r.envelope), r.replaceId)
            }
            val ui by vm.ui.collectAsStateWithLifecycle()
            AnalyzeScreen(
                ui,
                AnalyzeActions(
                    onCancel = { vm.cancel(); nav.popBackStack() },
                    onRetry = vm::retry,
                    onSettings = { nav.navigate(Routes.Settings) },
                    onDone = { id ->
                        if (r.replaceId != null) nav.popBackStack()
                        else nav.navigate(Routes.Project(id)) { popUpTo<Routes.Workspace>() }
                    },
                ),
            )
        }
        composable<Routes.Remix> { entry ->
            val r = entry.toRoute<Routes.Remix>()
            val vm = viewModel(key = "remix-${r.id}") { RemixViewModel(container, r.id) }
            val context = LocalContext.current
            val scope = rememberCoroutineScope()
            val project by vm.project.collectAsStateWithLifecycle()
            val tab by vm.tab.collectAsStateWithLifecycle()
            val previews by vm.previews.collectAsStateWithLifecycle()
            val keys by vm.keys.collectAsStateWithLifecycle()
            val concept by vm.concept.collectAsStateWithLifecycle()
            val art by vm.art.collectAsStateWithLifecycle()
            val existingArt by vm.existingArt.collectAsStateWithLifecycle()
            val variants by vm.variants.collectAsStateWithLifecycle()
            LaunchedEffect(vm) { vm.opened.collect { id -> nav.navigate(Routes.Project(id)) } }
            RemixScreen(
                RemixScreenState(project, tab, previews, keys, concept, art, existingArt, variants),
                RemixActions(
                    onBack = { nav.popBackStack() },
                    onTab = vm::setTab,
                    onStyle = { vm.setStyle(it) },
                    onRemix = vm::remix,
                    onCancelRemix = vm::cancelRemix,
                    onGenerate = vm::generateArt,
                    onCancelArt = vm::cancelArt,
                    onSaveArt = vm::saveArt,
                    onDiscardArt = vm::discardArt,
                    onShareArt = { b -> scope.launch { vm.shareArt(b)?.let(context::startActivity) } },
                    onOpen = { nav.navigate(Routes.Project(it)) },
                    onSettings = { nav.navigate(Routes.Settings) },
                ),
            )
        }
        composable<Routes.Ar> { entry ->
            val r = entry.toRoute<Routes.Ar>()
            val projectFlow = remember(r.id) { r.id?.let { container.projects.project(it) } ?: flowOf(null) }
            val project by projectFlow.collectAsStateWithLifecycle(null)
            val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())
            // Wait for the project before starting AR so the mode and model are right from the first frame.
            if (r.id == null || project != null) {
                ArScreen(
                    project = project,
                    unit = settings.unit,
                    startMode = if (r.measureOnly) ArMode.MEASURE else ArMode.VIEW,
                    canAnalyse = project?.entity?.photoFile != null,
                    actions = ArActions(
                        onBack = { nav.popBackStack() },
                        onMeasured = { env, again ->
                            val p = project
                            if (p == null) {
                                nav.previousBackStackEntry?.savedStateHandle?.set(MEASURED_KEY, EnvelopeArg.encode(env))
                                nav.popBackStack()
                            } else if (again) {
                                val photo = container.projects.file(p.id, p.entity.photoFile)
                                if (photo != null) {
                                    nav.navigate(Routes.Analyze(photo.absolutePath, envelope = EnvelopeArg.encode(env), replaceId = p.id)) {
                                        popUpTo<Routes.Project> { inclusive = false }
                                    }
                                }
                            } else {
                                container.scope.launch { container.projects.updateSpec(p.id, TeardownValidator.rescaleTo(p.teardown, env)) }
                                nav.popBackStack()
                            }
                        },
                    ),
                )
            }
        }
        composable<Routes.Settings> {
            val vm = viewModel { SettingsViewModel(container) }
            val state by vm.state.collectAsStateWithLifecycle()
            SettingsScreen(
                state,
                SettingsActions(
                    update = { vm.update(it) }, saveKey = { k, v -> vm.save(k, v) }, clearKey = { vm.clear(it) }, testKey = { vm.test(it) },
                    onAccount = { nav.navigate(Routes.Account) }, onBack = { nav.popBackStack() },
                ),
            )
        }
        composable<Routes.Account> {
            val vm = viewModel { AccountViewModel(container) }
            val ui by vm.ui.collectAsStateWithLifecycle()
            LaunchedEffect(vm) { deeplinkErrors.collect { vm.linkFailed(it) } }
            AccountScreen(ui, AccountActions(onBack = { nav.popBackStack() }, onSettings = { nav.navigate(Routes.Settings) }, vm = vm))
        }
    }
}
