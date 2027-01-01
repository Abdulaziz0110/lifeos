package uz.lifeos.app.feature.root

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import uz.lifeos.app.BuildConfig
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LifeOsTheme
import uz.lifeos.app.core.ui.LocalDaftar
import uz.lifeos.app.core.ui.LocalFinanceColors
import uz.lifeos.app.core.ui.LocalHideAmounts
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.Snack
import uz.lifeos.app.core.ui.linkColor
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.data.repo.ThemeMode
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.di.StartupState
import uz.lifeos.app.feature.accounts.AccountsScreen
import uz.lifeos.app.feature.backup.BackupScreen
import uz.lifeos.app.feature.capture.CaptureSheet
import uz.lifeos.app.feature.debts.DebtsScreen
import uz.lifeos.app.feature.debts.PersonScreen
import uz.lifeos.app.feature.entry.EntryMode
import uz.lifeos.app.feature.entry.EntryPanel
import uz.lifeos.app.feature.formulas.FormulasScreen
import uz.lifeos.app.feature.home.HomeScreen
import uz.lifeos.app.feature.money.PresetsScreen
import uz.lifeos.app.feature.more.DoctorScreen
import uz.lifeos.app.feature.more.MoreScreen
import uz.lifeos.app.feature.onboarding.OnboardingScreen
import uz.lifeos.app.feature.plan.PlanScreen
import uz.lifeos.app.feature.salary.SalaryScreen
import uz.lifeos.app.feature.settings.SettingsScreen
import uz.lifeos.app.feature.spend.SpendScreen
import uz.lifeos.app.feature.time.TimeScreen

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer yo'q") }

/** Marshrutlar. */
object Routes {
    const val HOME = "home"
    const val SPEND = "spend?cat={cat}"
    fun spend(categoryId: Long) = "spend?cat=$categoryId"
    const val DEBTS = "debts?f={f}"
    fun debts(filter: String) = "debts?f=$filter"
    const val PERSON = "person/{id}"
    fun person(id: Long) = "person/$id"
    const val MORE = "more"
    const val ENTRY = "entry?mode={mode}&person={person}&edit={edit}"
    fun entry(mode: EntryMode, person: String = "", edit: Long = 0L) = "entry?mode=${mode.name}&person=${android.net.Uri.encode(person)}&edit=$edit"
    const val ACCOUNTS = "accounts"
    const val TIME = "time"
    const val PLAN = "plan"
    const val SALARY = "salary"
    const val FORMULAS = "formulas"
    const val PRESETS = "presets"
    const val BACKUP = "backup"
    const val DOCTOR = "doctor"
    const val SETTINGS = "settings"
}

private data class Tab(val pattern: String, val target: String, @StringRes val label: Int, @DrawableRes val icon: Int)

private val tabs = listOf(
    Tab(Routes.HOME, Routes.HOME, R.string.tab_home, R.drawable.ic_nav_home),
    Tab(Routes.SPEND, Routes.spend(0L), R.string.tab_spend, R.drawable.ic_nav_spend),
    Tab(Routes.DEBTS, Routes.debts(""), R.string.tab_debt, R.drawable.ic_nav_debt),
    Tab(Routes.MORE, Routes.MORE, R.string.tab_more, R.drawable.ic_nav_more),
)

@Composable
fun LifeOsRoot(container: AppContainer, crashedLastTime: Boolean) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val startup by container.startupState.collectAsStateWithLifecycle()
    val s = settings
    LifeOsTheme(s?.theme ?: ThemeMode.SYSTEM) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                startup == StartupState.DB_NEWER -> BlockingMessage(R.string.db_newer_title, R.string.db_newer_text)
                s == null || startup == StartupState.CHECKING -> Box(Modifier.fillMaxSize().background(LocalDaftar.current.cover))
                else -> CompositionLocalProvider(LocalContainer provides container, LocalHideAmounts provides s.hideAmounts) {
                    if (!s.onboardingDone) OnboardingScreen() else MainScaffold(s, crashedLastTime)
                }
            }
        }
    }
}

@Composable
private fun BlockingMessage(@StringRes title: Int, @StringRes text: Int) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
        Text(stringResource(text), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun MainScaffold(settings: AppSettings, crashedLastTime: Boolean) {
    val c = LocalContainer.current
    val nav = rememberNavController()
    val snackHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snack = remember { Snack(snackHost, scope) }
    var captureOpen by rememberSaveable { mutableStateOf(false) }
    var crashNotice by rememberSaveable { mutableStateOf(crashedLastTime) }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val isTabRoot = tabs.any { it.pattern == route }
    val external by c.openRoute.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { c.updater.check(manual = false) }
    LaunchedEffect(external, route) {
        val target = external
        if (target != null && route != null) { c.openRoute.value = null; nav.navigate(target) { launchSingleTop = true } }
    }
    // «Saqlandi» xabari raqamli klaviaturani to'sib qolmasin
    LaunchedEffect(route) { if (route == Routes.ENTRY) snackHost.currentSnackbarData?.dismiss() }
    // Boshqa bo'limdan «orqaga» bosh ekranga qaytaradi
    BackHandler(isTabRoot && route != Routes.HOME) { nav.popBackStack(Routes.HOME, inclusive = false) }

    CompositionLocalProvider(LocalSnack provides snack) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f)) { Graph(nav) { captureOpen = true } }
                if (isTabRoot) BottomBar(nav, route)
            }
            SnackbarHost(snackHost, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 76.dp)) { data ->
                Snackbar(data, shape = MaterialTheme.shapes.medium, containerColor = MaterialTheme.colorScheme.inverseSurface, contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                    actionColor = MaterialTheme.colorScheme.inversePrimary)
            }
        }
        if (captureOpen) CaptureSheet(onDismiss = { captureOpen = false })
        if (crashNotice) AlertDialog(
            onDismissRequest = { crashNotice = false },
            confirmButton = { TextButton(onClick = { crashNotice = false }) { Text(stringResource(R.string.ok), color = linkColor()) } },
            text = { Text(stringResource(R.string.crash_notice), style = MaterialTheme.typography.bodyLarge) },
        ) else if (settings.seenVersion != BuildConfig.VERSION_CODE) {
            val seen = { scope.launch { c.settings.update { it.copy(seenVersion = BuildConfig.VERSION_CODE) } }; Unit }
            AlertDialog(
                onDismissRequest = seen,
                confirmButton = { TextButton(onClick = seen) { Text(stringResource(R.string.ok), color = linkColor()) } },
                title = { Text(stringResource(R.string.whats_new_title)) },
                text = { Text(stringResource(R.string.whats_new), style = MaterialTheme.typography.bodyLarge) },
            )
        }
    }
}

@Composable
private fun Graph(nav: NavHostController, onText: () -> Unit) {
    val c = LocalContainer.current
    val snack = LocalSnack.current
    val undoText = stringResource(R.string.undo)
    val back: () -> Unit = { nav.popBackStack() }
    NavHost(nav, startDestination = Routes.HOME, enterTransition = { fadeIn(tween(160)) }, exitTransition = { fadeOut(tween(90)) }) {
        composable(Routes.HOME) { HomeScreen(nav) }
        composable(Routes.SPEND, listOf(navArgument("cat") { type = NavType.LongType; defaultValue = 0L })) { e -> SpendScreen(nav, e.arguments?.getLong("cat") ?: 0L) }
        composable(Routes.DEBTS, listOf(navArgument("f") { type = NavType.StringType; defaultValue = "" })) { e -> DebtsScreen(nav, e.arguments?.getString("f") ?: "") }
        composable(Routes.MORE) { MoreScreen(nav) }
        composable(Routes.PERSON, listOf(navArgument("id") { type = NavType.LongType })) { e -> PersonScreen(e.arguments?.getLong("id") ?: 0L, nav) }
        composable(Routes.ENTRY, listOf(
            navArgument("mode") { type = NavType.StringType; defaultValue = EntryMode.SPEND.name },
            navArgument("person") { type = NavType.StringType; defaultValue = "" },
            navArgument("edit") { type = NavType.LongType; defaultValue = 0L },
        )) { e ->
            val mode = EntryMode.entries.firstOrNull { it.name == e.arguments?.getString("mode") } ?: EntryMode.SPEND
            EntryPanel(c, mode, e.arguments?.getString("person") ?: "", e.arguments?.getLong("edit") ?: 0L, onText = { nav.popBackStack(); onText() }, onDone = { done ->
                nav.popBackStack()
                snack?.show(done.message, undoText) { c.appScope.launch { done.undo() } }
            }, onClose = back)
        }
        composable(Routes.ACCOUNTS) { AccountsScreen(nav) }
        composable(Routes.TIME) { TimeScreen(back) }
        composable(Routes.PLAN) { PlanScreen(back) }
        composable(Routes.SALARY) { SalaryScreen(back) }
        composable(Routes.FORMULAS) { FormulasScreen(back) }
        composable(Routes.PRESETS) { PresetsScreen(back) }
        composable(Routes.BACKUP) { BackupScreen(back) }
        composable(Routes.DOCTOR) { DoctorScreen(back) }
        composable(Routes.SETTINGS) { SettingsScreen(back) { nav.navigate(Routes.DOCTOR) } }
    }
}

/** Pastki menyu: tanlangan bo'limda daftar xatcho'pi osilib turadi, o'rtada «yozish» tugmasi. */
@Composable
private fun BottomBar(nav: NavHostController, route: String?) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(scheme.surfaceContainerLow)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(scheme.outlineVariant))
        Row(Modifier.navigationBarsPadding().fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically) {
            TabItem(tabs[0], route, nav); TabItem(tabs[1], route, nav)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Box(Modifier.size(54.dp).clip(RoundedCornerShape(14.dp)).background(LocalDaftar.current.cover).clickable(role = Role.Button) { nav.navigate(Routes.entry(EntryMode.SPEND)) },
                    contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_plus), stringResource(R.string.new_transaction), tint = Color.White, modifier = Modifier.size(28.dp)) }
            }
            TabItem(tabs[2], route, nav); TabItem(tabs[3], route, nav)
        }
    }
}

@Composable
private fun RowScope.TabItem(t: Tab, route: String?, nav: NavHostController) {
    val on = route == t.pattern
    val color = if (on) LocalFinanceColors.current.receivable else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.weight(1f).fillMaxHeight().selectable(on, role = Role.Tab) {
            if (!on) nav.navigate(t.target) {
                popUpTo(nav.graph.findStartDestination().id)
                launchSingleTop = true
            }
        },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.width(34.dp).height(6.dp).clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)).background(if (on) LocalDaftar.current.margin else Color.Transparent))
        Icon(painterResource(t.icon), null, tint = color, modifier = Modifier.size(26.dp))
        Text(stringResource(t.label), style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, modifier = Modifier.padding(bottom = 7.dp))
    }
}
