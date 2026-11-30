package com.example.herdmanagementmobile.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Wersja 6: pola ogłoszenia wymagane przez portal jarmark.pl oraz stan publikacji w portalu.
 *
 * Migracja jest jawna, ponieważ migracja destrukcyjna usunęłaby dane lokalne, a znacznik
 * pobierania zmian (zapisany poza bazą) pozostałby — pobieranie przyrostowe nie odtworzyłoby
 * wtedy rekordów utworzonych wcześniej na serwerze.
 */
val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        listOf(
            "title TEXT",
            "purpose TEXT",
            "healthDocuments TEXT",
            "weightKg REAL",
            "jarmarkListingId TEXT",
            "jarmarkVersion TEXT",
            "jarmarkStatus TEXT",
            "jarmarkPublishedAt TEXT",
            "jarmarkExpiresAt TEXT",
            "jarmarkMessage TEXT",
            "jarmarkIdempotencyKey TEXT",
        ).forEach { column -> db.execSQL("ALTER TABLE listings ADD COLUMN $column") }
    }
}
