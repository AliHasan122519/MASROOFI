package com.masroofi.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.masroofi.app.data.repo.SettingKeys
import com.masroofi.app.data.repo.bool
import com.masroofi.app.domain.model.Treatment
import com.masroofi.app.ui.components.LocalHideBalances
import com.masroofi.app.ui.components.LocalPendingBaselines
import com.masroofi.app.ui.nav.Routes
import com.masroofi.app.ui.screens.*
import com.masroofi.app.ui.theme.MasroofiTheme

private data class Tab(val route: String, val label: String, val icon: ImageVector, val selected: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "الرئيسية", Icons.Outlined.Home, Icons.Rounded.Home),
    Tab(Routes.TRANSACTIONS, "العمليات", Icons.Outlined.ReceiptLong, Icons.Rounded.ReceiptLong),
    Tab(Routes.CARDS, "البطاقات", Icons.Outlined.CreditCard, Icons.Rounded.CreditCard),
    Tab(Routes.ME, "المزيد", Icons.Outlined.Menu, Icons.Rounded.Menu)
)

/**
 * Root composable: decides which stage to show (loading → welcome → sign-up → first account → lock → main app).
 * The whole UI is forced RTL (Arabic app) regardless of the device language.
 */
@Composable
fun AppRoot(vm: AppViewModel, locked: Boolean, onUnlocked: () -> Unit, biometric: (() -> Unit)?, onSecureChanged: () -> Unit, requestNotificationPermission: () -> Unit) {
    val boot by vm.boot.collectAsState()
    val b = boot
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MasroofiTheme(b?.settings?.get(SettingKeys.THEME) ?: "system") {
            val pending = remember(b?.settings) { b?.settings?.filter { it.key.startsWith("baseline_pending_") && it.value == "1" }?.keys?.mapNotNull { it.removePrefix("baseline_pending_").toLongOrNull() }?.toSet().orEmpty() }
            CompositionLocalProvider(LocalHideBalances provides (b?.settings?.bool(SettingKeys.HIDE_BALANCES, false) ?: false), LocalPendingBaselines provides pending) {
                var skippedFirst by rememberSaveable { mutableStateOf(false) }
                when {
                    b == null -> SplashScreen()
                    // No sign-up wall: a local profile is created silently; the first thing the user does is add a card.
                    b.user == null -> { LaunchedEffect(Unit) { vm.createProfile("مستخدمي", null) {} }; SplashScreen() }
                    locked -> LockScreen(vm.c.pin, b.user.displayName, biometric, onUnlocked)
                    b.accounts.isEmpty() && b.settings[SettingKeys.ONBOARDING_DONE] != "1" && !skippedFirst ->
                        FirstAccount(vm, onFinished = { vm.put(SettingKeys.ONBOARDING_DONE, "1") }, onSkip = { skippedFirst = true; vm.put(SettingKeys.ONBOARDING_DONE, "1") })
                    else -> {
                        LaunchedEffect(Unit) { requestNotificationPermission() }
                        MainNav(vm, onSecureChanged)
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstAccount(vm: AppViewModel, onFinished: () -> Unit, onSkip: () -> Unit) {
    val nav = rememberNavController()
    AddAccountScreen(vm, nav, firstRun = true, onDone = onFinished, onSkip = onSkip)
}

@Composable
private fun MainNav(vm: AppViewModel, onSecureChanged: () -> Unit) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val showBar = route in tabs.map { it.route }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBar) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                tabs.forEach { t ->
                    val sel = route == t.route
                    NavigationBarItem(
                        selected = sel,
                        onClick = { nav.navigate(t.route) { popUpTo(nav.graph.findStartDestination().id) { saveState = true }; launchSingleTop = true; restoreState = true } },
                        icon = { Icon(if (sel) t.selected else t.icon, t.label) }, label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primaryContainer, selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    ) { inner ->
        NavHost(nav, startDestination = Routes.HOME, modifier = Modifier.padding(inner).consumeWindowInsets(inner)) {
            composable(Routes.HOME) { HomeScreen(vm, nav) }
            composable(Routes.TRANSACTIONS) { TransactionsScreen(vm, nav) }
            composable(Routes.CARDS) { CardsScreen(vm, nav) }
            composable(Routes.REPORTS) { ReportsScreen(vm, nav, onBack = { nav.popBackStack() }) }
            composable(Routes.ME) { MeScreen(vm, nav) }
            composable(Routes.UNCATEGORIZED) { UncategorizedScreen(vm, nav) }
            composable(Routes.CATEGORY, listOf(navArgument("id") { type = NavType.LongType }, navArgument("from") { type = NavType.LongType }, navArgument("to") { type = NavType.LongType })) {
                val id = it.arguments!!.getLong("id")
                val cats by vm.categories.collectAsState()
                TransactionsScreen(vm, nav, cats.firstOrNull { c -> c.id == id }?.name ?: "التصنيف",
                    TxFilter(categoryId = id, from = it.arguments!!.getLong("from"), to = it.arguments!!.getLong("to"), treatment = Treatment.EXPENSE, countedOnly = true)) { nav.popBackStack() }
            }

            composable(Routes.ADD_ACCOUNT) { AddAccountScreen(vm, nav) }
            composable(Routes.ACCOUNT, listOf(navArgument("id") { type = NavType.LongType })) { AccountDetailsScreen(vm, nav, it.arguments!!.getLong("id")) }
            composable(Routes.TX, listOf(navArgument("id") { type = NavType.LongType })) { TransactionDetailsScreen(vm, nav, it.arguments!!.getLong("id")) }
            composable(Routes.ADD_EXPENSE) { AddTransactionScreen(vm, nav, income = false) }
            composable(Routes.ADD_INCOME) { AddTransactionScreen(vm, nav, income = true) }
            composable(Routes.TRANSFER) { TransferScreen(vm, nav) }
            composable(Routes.REVIEW) { ReviewScreen(vm, nav) }
            composable(Routes.RECONCILE, listOf(navArgument("id") { type = NavType.LongType })) { ReconcileScreen(vm, nav, it.arguments!!.getLong("id")) }
            composable(Routes.EXPENSES) { TransactionsScreen(vm, nav, "المصروفات", TxFilter(treatment = Treatment.EXPENSE)) { nav.popBackStack() } }
            composable(Routes.INCOME) { TransactionsScreen(vm, nav, "الدخل", TxFilter(treatment = Treatment.INCOME)) { nav.popBackStack() } }
            composable(Routes.CATEGORIES) { CategoriesScreen(vm, nav) }
            composable(Routes.BUDGET) { BudgetScreen(vm, nav) }
            composable(Routes.GOALS) { GoalsScreen(vm, nav) }
            composable(Routes.SAVINGS) { SavingsScreen(vm, nav) }
            composable(Routes.BILLS) { BillsScreen(vm, nav) }
            composable(Routes.ASSISTANT) { AssistantScreen(vm, nav) }
            composable(Routes.NOTIFICATIONS) { NotificationsScreen(vm, nav) }
            composable(Routes.SETTINGS) { SettingsScreen(vm, nav) }
            composable(Routes.PRIVACY) { PrivacySecurityScreen(vm, nav, onSecureChanged) }
            composable(Routes.TEMPLATES) { TemplatesScreen(vm, nav) }
            composable(Routes.MONITORED) { MonitoredAppsScreen(vm, nav) }
            composable(Routes.ABOUT) { AboutScreen(nav) }
            composable(Routes.BACKUP) { BackupScreen(vm, nav) }
        }
    }
}
