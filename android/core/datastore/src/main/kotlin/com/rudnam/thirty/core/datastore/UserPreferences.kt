package com.rudnam.thirty.core.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.Moments
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** Light, dark, or whatever the phone uses (Settings › Appearance). */
enum class Appearance(val key: String) {
    System("auto"),
    Light("light"),
    Dark("dark"),
    ;

    companion object {
        fun fromKey(key: String?): Appearance = entries.firstOrNull { it.key == key } ?: System
    }
}

data class UserPreferences(
    val appearance: Appearance = Appearance.System,
    /** The newest update the user said "Later" to: not offered again until a newer one. */
    val updateLaterVersion: Int = 0,
    /** The clock times of Before work, Lunch, After work and Before bed. */
    val moments: Moments = Moments(),
    /** The last day whose "One line for today?" was skipped: it isn't asked again. */
    val lineSkipped: LocalDate? = null,
)

/** The user's choices about this phone's app, and who was last signed in, kept on the phone. */
@Singleton
class UserPreferencesRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) {
    val preferences: Flow<UserPreferences> = dataStore.data.map { p ->
        UserPreferences(
            appearance = Appearance.fromKey(p[APPEARANCE]),
            updateLaterVersion = p[UPDATE_LATER] ?: 0,
            moments = Moment.entries.fold(Moments()) { m, moment ->
                p[momentKey(moment)]?.let { minutes -> m.with(moment, LocalTime.of(minutes / 60 % 24, minutes % 60)) } ?: m
            },
            lineSkipped = p[LINE_SKIPPED]?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    }

    suspend fun setMoment(moment: Moment, time: LocalTime) {
        dataStore.edit { it[momentKey(moment)] = time.hour * 60 + time.minute }
    }

    suspend fun skipLine(date: LocalDate) {
        dataStore.edit { it[LINE_SKIPPED] = date.toString() }
    }

    suspend fun setAppearance(appearance: Appearance) {
        dataStore.edit { it[APPEARANCE] = appearance.key }
    }

    suspend fun updateLater(versionCode: Int) {
        dataStore.edit { it[UPDATE_LATER] = versionCode }
    }

    /** Who was signed in when the server last said, so the app can show it offline; null once they sign out. */
    val me: Flow<Me?> = dataStore.data.map { p ->
        p[ME_EMAIL]?.let { Me(it, hasPassword = p[ME_PASSWORD] ?: true, confirmEmail = p[ME_CONFIRM] ?: false, demo = p[ME_DEMO] ?: false) }
    }

    suspend fun setMe(me: Me?) {
        dataStore.edit {
            if (me == null) {
                it.remove(ME_EMAIL)
                it.remove(ME_PASSWORD)
                it.remove(ME_DEMO)
                it.remove(ME_CONFIRM)
            } else {
                it[ME_EMAIL] = me.email
                it[ME_PASSWORD] = me.hasPassword
                it[ME_DEMO] = me.demo
                it[ME_CONFIRM] = me.confirmEmail
            }
        }
    }

    private companion object {
        val APPEARANCE = stringPreferencesKey("appearance")
        val UPDATE_LATER = intPreferencesKey("update_later")
        val ME_EMAIL = stringPreferencesKey("me_email")
        val ME_PASSWORD = booleanPreferencesKey("me_has_password")
        val ME_DEMO = booleanPreferencesKey("me_demo")
        val ME_CONFIRM = booleanPreferencesKey("me_confirm_email")
        val LINE_SKIPPED = stringPreferencesKey("line_skipped")

        /** Minutes after midnight. */
        fun momentKey(moment: Moment) = intPreferencesKey("moment_${moment.key}")
    }
}
