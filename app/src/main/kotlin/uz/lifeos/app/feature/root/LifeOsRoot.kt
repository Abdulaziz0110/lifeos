package uz.lifeos.app.feature.root

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import uz.lifeos.app.R
import uz.lifeos.app.core.ui.LifeOsTheme
import uz.lifeos.app.core.ui.LocalHideAmounts
import uz.lifeos.app.core.ui.LocalSnack
import uz.lifeos.app.core.ui.Snack
import uz.lifeos.app.data.repo.AppSettings
import uz.lifeos.app.di.AppContainer
import uz.lifeos.app.di.StartupState
import uz.lifeos.app.feature.backup.BackupScreen
import uz.lifeos.app.feature.capture.CaptureSheet
import uz.lifeos.app.feature.debts.DebtDetailScreen
import uz.lifeos.app.feature.debts.DebtsScreen
import uz.lifeos.app.feature.formulas.FormulasScreen
import uz.lifeos.app.feature.money.MoneyScreen
import uz.lifeos.app.feature.money.PresetsScreen
import uz.lifeos.app.feature.money.TxEditorScreen
import uz.lifeos.app.feature.more.DoctorScreen
import uz.lifeos.app.feature.more.MoreScreen
import uz.lifeos.app.feature.onboarding.OnboardingScreen
import uz.lifeos.app.feature.plan.PlanScreen
import uz.lifeos.app.feature.salary.SalaryScreen
import uz.lifeos.app.feature.settings.SettingsScreen
import uz.lifeos.app.feature.time.TimeScreen
import uz.lifeos.app.feature.today.TodayScreen

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer yo'q") }

/** Marshrutlar (string asosida — 9.1; type-safe routes o'rniga, STATUS.md). */
object Routes {
    const val TODAY = "today"
    const val MONEY = "money"
    const val TIME = "time"
    const val PLAN = "plan"
    const val MORE = "more"
    const val TX_EDITOR = "tx?type={type}"
    fun txEditor(type: String) = "tx?type=$type"
    const val SALARY = "salary"
    const val DEBTS = "debts"
    const val DEBT = "debt/{id}"
    fun debt(id: Long) = "debt/$id"
    const val FORMULAS = "formulas"
    const val PRESETS = "presets"
    const val BACKUP = "backup"
    const val DOCTOR = "doctor"
    const val SETTINGS = "settings"
}

private data class Tab(val route: String, @StringRes val label: Int, @DrawableRes val icon: Int)

private val tabs = listOf(
    Tab(Routes.TODAY, R.string.tab_today, R.drawable.ic_nav_today),
    Tab(Routes.MONEY, R.string.tab_money, R.drawable.ic_nav_money),
    Tab(Routes.TIME, R.string.tab_time, R.drawable.ic_nav_time),
    Tab(Routes.PLAN, R.string.tab_plan, R.drawable.ic_nav_plan),
    Tab(Routes.MORE, R.string.tab_more, R.drawable.ic_nav_more),
)

@Composable
fun LifeOsRoot(container: AppContainer, crashedLastTime: Boolean) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
    val startup by container.startupState.collectAsStateWithLifecycle()
    val s = settings
    LifeOsTheme(s?.theme ?: uz.lifeos.app.data.repo.ThemeMode.SYSTEM) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                startup == StartupState.DB_NEWER -> BlockingMessage(R.string.db_newer_title, R.string.db_newer_text)
                s == null || startup == StartupState.CHECKING -> Box(Modifier.fillMaxSize())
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
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun MainScaffold(settings: AppSettings, crashedLastTime: Boolean) {
    val nav = rememberNavController()
    val snackHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val snack = remember { Snack(snackHost, scope) }
    var captureOpen by rememberSaveable { mutableStateOf(false) }
    var crashNotice by rememberSaveable { mutableStateOf(crashedLastTime) }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val isTabRoot = tabs.any { it.route == route }

    CompositionLocalProvider(LocalSnack provides snack) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackHost) },
            bottomBar = { if (isTabRoot) BottomBar(nav, route) },
            floatingActionButton = {
                if (isTabRoot && route != Routes.MORE) {
                    FloatingActionButton(onClick = { captureOpen = true }) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.capture_title))
                    }
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = Routes.TODAY,
                modifier = Modifier.padding(padding),
                enterTransition = { fadeIn(tween(200)) },
                exitTransition = { fadeOut(tween(100)) },
            ) {
                composable(Routes.TODAY) { TodayScreen(nav) }
                composable(Routes.MONEY) { MoneyScreen(nav) }
                composable(Routes.TIME) { TimeScreen() }
                composable(Routes.PLAN) { PlanScreen() }
                composable(Routes.MORE) { MoreScreen(nav) }
                composable(Routes.TX_EDITOR, arguments = listOf(navArgument("type") { type = NavType.StringType; defaultValue = "EXPENSE" })) { e ->
                    TxEditorScreen(initialType = e.arguments?.getString("type") ?: "EXPENSE", onDone = { nav.popBackStack() })
                }
                composable(Routes.SALARY) { SalaryScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.DEBTS) { DebtsScreen(nav) }
                composable(Routes.DEBT, arguments = listOf(navArgument("id") { type = NavType.LongType })) { e ->
                    DebtDetailScreen(id = e.arguments?.getLong("id") ?: 0L, onBack = { nav.popBackStack() })
                }
                composable(Routes.FORMULAS) { FormulasScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.PRESETS) { PresetsScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.BACKUP) { BackupScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.DOCTOR) { DoctorScreen(onBack = { nav.popBackStack() }) }
                composable(Routes.SETTINGS) { SettingsScreen(onBack = { nav.popBackStack() }) }
            }
        }
        if (captureOpen) CaptureSheet(onDismiss = { captureOpen = false })
        if (crashNotice) {
            AlertDialog(
                onDismissRequest = { crashNotice = false },
                confirmButton = { TextButton(onClick = { crashNotice = false }) { Text(stringResource(R.string.ok)) } },
                text = { Text(stringResource(R.string.crash_notice)) },
            )
        }
    }
}

@Composable
private fun BottomBar(nav: NavHostController, route: String?) {
    NavigationBar {
        tabs.forEach { t ->
            NavigationBarItem(
                selected = route == t.route,
                onClick = {
                    nav.navigate(t.route) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                },
                icon = { Icon(painterResource(t.icon), contentDescription = null) },
                label = { Text(stringResource(t.label)) },
            )
        }
    }
}
