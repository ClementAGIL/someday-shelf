package com.clementagil.somedayshelf.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ViewWeek
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.clementagil.somedayshelf.R
import com.clementagil.somedayshelf.core.model.BookFormat
import com.clementagil.somedayshelf.gamification.BadgeUnlocksViewModel
import com.clementagil.somedayshelf.gamification.ShelfDestination
import com.clementagil.somedayshelf.library.LibraryDestination
import com.clementagil.somedayshelf.library.LibraryItem
import com.clementagil.somedayshelf.reader.epub.EpubReaderDestination
import com.clementagil.somedayshelf.player.MiniPlayer
import com.clementagil.somedayshelf.player.PlayerDestination
import com.clementagil.somedayshelf.reader.paged.ComicReaderViewModel
import com.clementagil.somedayshelf.reader.paged.PagedReaderDestination
import com.clementagil.somedayshelf.reader.pdf.PdfReaderViewModel
import com.clementagil.somedayshelf.reader.txt.TxtReaderDestination
import com.clementagil.somedayshelf.recap.RecapDestination
import com.clementagil.somedayshelf.recap.RecapHistoryDestination
import com.clementagil.somedayshelf.recap.RecapPeriod
import com.clementagil.somedayshelf.recap.RecapPromptViewModel
import com.clementagil.somedayshelf.settings.SettingsDestination
import com.clementagil.somedayshelf.stats.StatsDestination
import com.clementagil.somedayshelf.library.folders.FoldersDestination
import kotlin.reflect.KClass

private data class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @param:StringRes val label: Int,
    val icon: ImageVector,
)

private val topLevelDestinations = listOf(
    TopLevelDestination(LibraryRoute, LibraryRoute::class, R.string.nav_library, Icons.AutoMirrored.Outlined.LibraryBooks),
    TopLevelDestination(StatsRoute, StatsRoute::class, R.string.nav_stats, Icons.Outlined.BarChart),
    TopLevelDestination(ShelfRoute, ShelfRoute::class, R.string.nav_shelf, Icons.Outlined.ViewWeek),
    TopLevelDestination(SettingsRoute, SettingsRoute::class, R.string.nav_settings, Icons.Outlined.Settings),
)

private fun NavDestination?.isIn(routeClass: KClass<*>): Boolean =
    this?.hierarchy?.any { it.hasRoute(routeClass) } == true

private fun RecapPeriod.toRoute() = RecapRoute(type.name, start.toEpochDay())

/** Ebook formats that have a reader. */
private val READABLE_FORMATS = BookFormat.entries.toSet()

@Composable
fun SomedayShelfRoot() {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    val showBottomBar = topLevelDestinations.any { currentDestination.isIn(it.routeClass) }

    // A recap of the period that just ended is shown once, unless the app was opened from a notification.
    val recapPrompt: RecapPromptViewModel = hiltViewModel()
    val pendingRecap by recapPrompt.pending.collectAsStateWithLifecycle()
    LaunchedEffect(pendingRecap) {
        val period = pendingRecap ?: return@LaunchedEffect
        if (DeepLinks.pending.value == null) navController.navigate(period.toRoute())
        recapPrompt.consumed()
    }

    val deepLink by DeepLinks.pending.collectAsStateWithLifecycle()
    LaunchedEffect(deepLink) {
        when (val link = deepLink ?: return@LaunchedEffect) {
            is DeepLink.Book -> navController.navigate(ReaderRoute(link.bookId, link.format))
            is DeepLink.Audiobook -> navController.navigate(PlayerRoute(link.audiobookId))
        }
        DeepLinks.consumed()
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val badgeUnlocks: BadgeUnlocksViewModel = hiltViewModel()
    val resources = LocalResources.current
    LaunchedEffect(badgeUnlocks) {
        badgeUnlocks.newBadges.collect { badges ->
            val message = if (badges.size == 1) {
                resources.getString(R.string.badge_unlocked_one, resources.getString(badges.first().title))
            } else {
                resources.getQuantityString(R.plurals.badge_unlocked_many, badges.size, badges.size)
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        // Each screen owns its top insets (its TopAppBar); the root only reserves the bottom bar.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) Column {
                MiniPlayer(onOpen = { navController.navigate(PlayerRoute(it)) })
                NavigationBar {
                    topLevelDestinations.forEach { dest ->
                        NavigationBarItem(
                            selected = currentDestination.isIn(dest.routeClass),
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(dest.icon, contentDescription = null) },
                            label = { Text(stringResource(dest.label)) },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = LibraryRoute,
            modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding),
        ) {
            composable<LibraryRoute> {
                LibraryDestination(
                    onManageFolders = { navController.navigate(FoldersRoute) },
                    canOpen = { it !is LibraryItem.Ebook || it.book.format in READABLE_FORMATS },
                    onOpen = { item ->
                        when (item) {
                            is LibraryItem.Ebook -> navController.navigate(ReaderRoute(item.id, item.book.format.name))
                            is LibraryItem.Audio -> navController.navigate(PlayerRoute(item.id))
                        }
                    },
                )
            }
            composable<PlayerRoute> { PlayerDestination(onBack = { navController.popBackStack() }) }
            composable<ReaderRoute> { entry ->
                val onBack: () -> Unit = { navController.popBackStack() }
                when (entry.toRoute<ReaderRoute>().format) {
                    BookFormat.PDF.name -> PagedReaderDestination(hiltViewModel<PdfReaderViewModel>(), onBack)
                    BookFormat.CBZ.name -> PagedReaderDestination(hiltViewModel<ComicReaderViewModel>(), onBack)
                    BookFormat.TXT.name -> TxtReaderDestination(onBack)
                    else -> EpubReaderDestination(onBack)
                }
            }
            composable<FoldersRoute> { FoldersDestination(onBack = navController::popBackStack) }
            composable<StatsRoute> { StatsDestination(onOpenRecaps = { navController.navigate(RecapHistoryRoute) }) }
            composable<RecapHistoryRoute> {
                RecapHistoryDestination(
                    onBack = { navController.popBackStack() },
                    onOpen = { navController.navigate(it.toRoute()) },
                )
            }
            composable<RecapRoute> { RecapDestination(onClose = { navController.popBackStack() }) }
            composable<ShelfRoute> { ShelfDestination() }
            composable<SettingsRoute> { SettingsDestination(onManageFolders = { navController.navigate(FoldersRoute) }) }
        }
    }
}
