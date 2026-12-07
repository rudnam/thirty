package com.rudnam.thirty.core.network.model

import com.rudnam.thirty.core.model.ChangelogEntry
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

// The server's JSON, as the Go handlers write it (web/src/api.ts has the same shapes).
// Unknown fields are ignored, so the server can add some without breaking this build.

@Serializable
data class NetworkError(val error: String = "")

@Serializable
data class NetworkMe(
    val email: String,
    @SerialName("has_password") val hasPassword: Boolean = true,
    @SerialName("confirm_email") val confirmEmail: Boolean = false,
    val demo: Boolean = false,
    /** A new session's token, given to the app only. */
    val token: String? = null,
)

fun NetworkMe.asModel() = Me(email, hasPassword, confirmEmail, demo)

@Serializable
data class NetworkAuthOptions(val google: Boolean = false, val demo: Boolean = false, val reset: Boolean = false)

@Serializable
data class NetworkCredentials(val email: String, val password: String)

@Serializable
data class NetworkDemo(val tz: String)

@Serializable
data class NetworkAppCode(val code: String, val verifier: String)

/** DELETE /api/me: the password, or for an account without one, the email (explicitNulls is off, so only one is sent). */
@Serializable
data class NetworkDeleteAccount(val password: String? = null, val email: String? = null)

/** A day (internal/days): dates are the phone's local dates, times RFC 3339. */
@Serializable
data class NetworkDay(
    val date: String,
    val target: String,
    val at: String = "",
    val status: String,
    @SerialName("elapsed_ms") val elapsedMs: Long = 0,
    @SerialName("run_started_at") val runStartedAt: String? = null,
    @SerialName("rolled_from") val rolledFrom: String? = null,
    @SerialName("completed_at") val completedAt: String? = null,
    val line: String = "",
    @SerialName("updated_at") val updatedAt: String,
)

@Serializable
data class NetworkDays(val days: List<NetworkDay> = emptyList(), val cursor: Long = 0)

// Go writes times as RFC 3339 with an offset, which older Androids' Instant.parse refuses.
private fun instant(s: String): Instant = OffsetDateTime.parse(s).toInstant()

/** Null for a status this build doesn't know (a newer server's): the day is left alone. */
fun NetworkDay.asModel(): Day? {
    val status = Status.of(status) ?: return null
    return Day(
        date = LocalDate.parse(date),
        target = target,
        at = When.of(at),
        status = status,
        elapsedMs = elapsedMs,
        runStartedAt = runStartedAt?.let(::instant),
        rolledFrom = rolledFrom?.let(LocalDate::parse),
        completedAt = completedAt?.let(::instant),
        line = line,
        updatedAt = instant(updatedAt),
    )
}

fun Day.asNetwork() = NetworkDay(
    date = date.toString(),
    target = target,
    at = at.key,
    status = status.key,
    elapsedMs = elapsedMs,
    runStartedAt = runStartedAt?.toString(),
    rolledFrom = rolledFrom?.toString(),
    completedAt = completedAt?.toString(),
    line = line,
    updatedAt = updatedAt.toString(),
)

@Serializable
data class NetworkChangelogEntry(
    val version: Int,
    @SerialName("version_name") val versionName: String = "",
    val en: List<String> = emptyList(),
    val ja: List<String> = emptyList(),
)

fun NetworkChangelogEntry.asModel() = ChangelogEntry(version, versionName, en, ja)

@Serializable
data class NetworkApk(
    val url: String,
    val size: Long = 0,
    val version: Int? = null,
    @SerialName("version_name") val versionName: String? = null,
    val changelog: List<NetworkChangelogEntry> = emptyList(),
)

@Serializable
data class NetworkDownloads(val android: NetworkApk? = null)
