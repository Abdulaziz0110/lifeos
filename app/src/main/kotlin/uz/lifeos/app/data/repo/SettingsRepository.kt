package uz.lifeos.app.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class AppSettings(
    val baseCurrency: String = "UZS",
    val theme: ThemeMode = ThemeMode.SYSTEM,
    /** FLAG_SECURE: skrinshot va recent preview bloklanadi (default yoqilgan, 19.2-4). */
    val secureScreen: Boolean = true,
    /** Summalarni yashirish (Privacy mode). */
    val hideAmounts: Boolean = false,
    val reserveMinor: Long = 0L,
    val onboardingDone: Boolean = false,
    val haptics: Boolean = true,
    val ongoingNotification: Boolean = true,
    val defaultAccountId: Long = 0L,
    /** Oxirgi ishlatilgan hisob - keyingi yozuvda o'zi tanlanadi. */
    val lastAccountId: Long = 0L,
    /** Oylik sarf chegarasi (0 - qo'yilmagan). */
    val monthLimitMinor: Long = 0L,
    /** Oxirgi ko'rilgan versiya («Nima yangi» oynasi uchun). */
    val seenVersion: Int = 0,
    val updateCheckedAtMs: Long = 0L,
)

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {
    private object K {
        val baseCurrency = stringPreferencesKey("base_currency")
        val theme = stringPreferencesKey("theme")
        val secure = booleanPreferencesKey("secure_screen")
        val hide = booleanPreferencesKey("hide_amounts")
        val reserve = longPreferencesKey("reserve_minor")
        val onboarding = booleanPreferencesKey("onboarding_done")
        val haptics = booleanPreferencesKey("haptics")
        val ongoing = booleanPreferencesKey("ongoing_notification")
        val defaultAccount = longPreferencesKey("default_account")
        val lastAccount = longPreferencesKey("last_account")
        val monthLimit = longPreferencesKey("month_limit")
        val seenVersion = intPreferencesKey("seen_version")
        val updateChecked = longPreferencesKey("update_checked")
    }

    private fun read(p: Preferences) = AppSettings(
        baseCurrency = p[K.baseCurrency] ?: "UZS",
        theme = ThemeMode.entries.firstOrNull { it.name == p[K.theme] } ?: ThemeMode.SYSTEM,
        secureScreen = p[K.secure] ?: true,
        hideAmounts = p[K.hide] ?: false,
        reserveMinor = p[K.reserve] ?: 0L,
        onboardingDone = p[K.onboarding] ?: false,
        haptics = p[K.haptics] ?: true,
        ongoingNotification = p[K.ongoing] ?: true,
        defaultAccountId = p[K.defaultAccount] ?: 0L,
        lastAccountId = p[K.lastAccount] ?: 0L,
        monthLimitMinor = p[K.monthLimit] ?: 0L,
        seenVersion = p[K.seenVersion] ?: 0,
        updateCheckedAtMs = p[K.updateChecked] ?: 0L,
    )

    val settings: Flow<AppSettings> = context.dataStore.data.map(::read)

    suspend fun current(): AppSettings = settings.first()

    suspend fun update(block: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = read(p)
            val n = block(cur)
            p[K.baseCurrency] = n.baseCurrency
            p[K.theme] = n.theme.name
            p[K.secure] = n.secureScreen
            p[K.hide] = n.hideAmounts
            p[K.reserve] = n.reserveMinor
            p[K.onboarding] = n.onboardingDone
            p[K.haptics] = n.haptics
            p[K.ongoing] = n.ongoingNotification
            p[K.defaultAccount] = n.defaultAccountId
            p[K.lastAccount] = n.lastAccountId
            p[K.monthLimit] = n.monthLimitMinor
            p[K.seenVersion] = n.seenVersion
            p[K.updateChecked] = n.updateCheckedAtMs
        }
    }
}
