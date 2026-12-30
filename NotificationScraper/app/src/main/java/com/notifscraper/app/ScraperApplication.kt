package com.notifscraper.app

import android.app.Application
import com.notifscraper.app.data.local.AppDatabase
import com.notifscraper.app.data.local.ScraperPreferences

class ScraperApplication : Application() {
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val preferences: ScraperPreferences by lazy { ScraperPreferences(this) }
}
