package com.zh.jianji.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zh.jianji.ui.accounts.AccountsScreen
import com.zh.jianji.ui.bills.BillsScreen
import com.zh.jianji.ui.budget.BudgetScreen
import com.zh.jianji.ui.categories.CategoriesScreen
import com.zh.jianji.ui.edit.EditTransactionScreen
import com.zh.jianji.ui.home.HomeScreen
import com.zh.jianji.ui.profile.ProfileScreen
import com.zh.jianji.ui.stats.StatsScreen
import com.zh.jianji.widget.WidgetNavigation

private data class TopTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val topTabs = listOf(
    TopTab("home", "首页", Icons.Rounded.Home, Icons.Outlined.Home),
    TopTab("bills", "账单", Icons.AutoMirrored.Rounded.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
    TopTab("stats", "统计", Icons.Rounded.PieChart, Icons.Outlined.PieChart),
    TopTab("profile", "我的", Icons.Rounded.Person, Icons.Outlined.Person)
)

/** 底部四个主 Tab + 二级页面的导航容器；widgetDestination 为小部件点击带来的目标页。 */
@Composable
fun AppNav(
    widgetDestination: String? = null,
    onWidgetDestinationHandled: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = topTabs.any { it.route == currentRoute }
    // 从统计页年度视图点某个月份时，把目标月份带到账单页；账单页消费后清空
    var pendingBillsMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val navigateTopTab: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    // 小部件点击：消费一次后立刻通知清空，避免重组重复跳转
    LaunchedEffect(widgetDestination) {
        when (widgetDestination) {
            WidgetNavigation.DEST_HOME, WidgetNavigation.DEST_STATS -> {
                // 小部件可能把 App 从二级页（如预算页）直接唤到前台：先不保存状态地弹掉
                // 起始页之上的二级页，再按底部 Tab 的规则切换。否则二级页会被 saveState
                // 记在起始页名下，之后点底部「首页」时又被 restoreState 恢复出来。
                navController.popBackStack(
                    navController.graph.findStartDestination().id,
                    inclusive = false,
                    saveState = false
                )
                navigateTopTab(widgetDestination)
            }
            WidgetNavigation.DEST_BUDGET -> navController.navigate("budget") { launchSingleTop = true }
        }
        if (widgetDestination != null) onWidgetDestinationHandled()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    // 细分隔线让底栏与内容区有清晰的层次
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        topTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navigateTopTab(tab.route)
                                    }
                                },
                                icon = {
                                    Icon(
                                        if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(innerPadding)
        ) {
            composable("home") {
                HomeScreen(onOpenBudget = { navController.navigate("budget") })
            }
            composable("bills") {
                BillsScreen(
                    onOpenTransaction = { txId -> navController.navigate("edit?txId=$txId") },
                    requestedMonthKey = pendingBillsMonth,
                    onRequestedMonthHandled = { pendingBillsMonth = null }
                )
            }
            composable("stats") {
                StatsScreen(
                    onOpenBudget = { monthKey -> navController.navigate("budget?month=$monthKey") },
                    onOpenMonthBills = { monthKey ->
                        pendingBillsMonth = monthKey
                        navController.navigate("bills") {
                            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }
            composable("profile") {
                ProfileScreen(
                    onOpenBudget = { navController.navigate("budget") },
                    onOpenAccounts = { navController.navigate("accounts") },
                    onOpenCategories = { navController.navigate("categories") }
                )
            }
            composable(
                route = "edit?txId={txId}",
                arguments = listOf(navArgument("txId") {
                    type = NavType.StringType
                    defaultValue = ""
                })
            ) { entry ->
                val txId = entry.arguments?.getString("txId").orEmpty()
                EditTransactionScreen(txId = txId, onBack = { navController.popBackStack() })
            }
            composable(
                route = "budget?month={month}",
                arguments = listOf(navArgument("month") {
                    type = NavType.StringType
                    defaultValue = ""
                })
            ) { entry ->
                BudgetScreen(
                    initialMonthKey = entry.arguments?.getString("month")?.takeIf { it.isNotBlank() },
                    onBack = { navController.popBackStack() }
                )
            }
            composable("accounts") {
                AccountsScreen(onBack = { navController.popBackStack() })
            }
            composable("categories") {
                CategoriesScreen(onBack = { navController.popBackStack() })
            }
        }
    }
}
