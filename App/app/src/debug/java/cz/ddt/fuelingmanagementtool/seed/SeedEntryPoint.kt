package cz.ddt.fuelingmanagementtool.seed

import cz.ddt.fuelingmanagementtool.data.local.AppDatabase
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Přístup k databázi z Hiltu pro seed skript (jen debug build).
 * Seed tak používá stejnou instanci databáze jako zbytek aplikace.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SeedEntryPoint {
    fun database(): AppDatabase
}