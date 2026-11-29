package com.clementagil.somedayshelf.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe navigation routes. Top-level tabs are objects; detail screens carry arguments. */
@Serializable data object LibraryRoute

@Serializable data object StatsRoute

@Serializable data object ShelfRoute

@Serializable data object SettingsRoute

@Serializable data object FoldersRoute

@Serializable data class ReaderRoute(val bookId: Long)
