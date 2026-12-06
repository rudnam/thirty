package com.rudnam.thirty.core.testing

import com.rudnam.thirty.core.data.AuthRepository
import com.rudnam.thirty.core.data.GoogleResult
import com.rudnam.thirty.core.data.GoogleReturn
import com.rudnam.thirty.core.data.DayEffects
import com.rudnam.thirty.core.data.DaysRepository
import com.rudnam.thirty.core.data.Outcome
import com.rudnam.thirty.core.data.UpdateRepository
import com.rudnam.thirty.core.data.UserRepository
import com.rudnam.thirty.core.datastore.SessionStore
import com.rudnam.thirty.core.model.AppUpdate
import com.rudnam.thirty.core.model.AuthOptions
import com.rudnam.thirty.core.model.Me
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.reduce
import com.rudnam.thirty.core.model.settle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Clock

/**
 * In-memory stand-ins for the repositories, for ViewModel and screen tests.
 * [next] is what the next call answers (Offline, a refusal) instead of Done.
 */
class FakeAuthRepository(var options: AuthOptions = AuthOptions(google = true, demo = true, reset = true)) : AuthRepository {
    var next: Outcome<Unit> = Outcome.Done(Unit)
    val signedIn = mutableListOf<String>()

    override suspend fun options() = options
    override suspend fun signIn(email: String, password: String) = next.also { if (it is Outcome.Done) signedIn += email }
    override suspend fun signUp(email: String, password: String) = next.also { if (it is Outcome.Done) signedIn += email }
    override suspend fun startDemo() = next
    override fun googleSignInUrl() = "https://thirty.example/api/auth/google?app_challenge=x"
    override suspend fun finishGoogle(back: GoogleReturn): GoogleResult =
        if (back.code != null) GoogleResult.SignedIn else GoogleResult.Failed(back.error ?: "failed")
    override fun websiteUrl() = "https://thirty.example/app/"
}

class FakeUserRepository(me: Me? = Me("ada@example.com")) : UserRepository {
    val meFlow = MutableStateFlow(me)
    var next: Outcome<Unit> = Outcome.Done(Unit)
    var signedOut = false
    var deletedWith: Pair<String?, String?>? = null

    override val me: Flow<Me?> = meFlow
    override suspend fun refreshMe(): Outcome<Me> = meFlow.value?.let { Outcome.Done(it) } ?: Outcome.SignedOut
    override suspend fun signOut() {
        signedOut = true
        meFlow.value = null
    }
    override suspend fun resendConfirmation() = next
    override suspend fun deleteAccount(password: String?, email: String?) = next.also {
        if (it is Outcome.Done) {
            deletedWith = password to email
            meFlow.value = null
        }
    }
}

class FakeUpdateRepository(var update: AppUpdate? = null) : UpdateRepository {
    var checks = 0
    var skipped = 0

    override suspend fun check(): AppUpdate? = update.also { checks++ }?.takeIf { it.versionCode > skipped }
    override suspend fun later(update: AppUpdate) {
        skipped = update.versionCode
    }
}

/** The days in memory, through the real reducer, at [clock]'s time. */
class FakeDaysRepository(private val clock: Clock, days: List<Day> = emptyList()) : DaysRepository {
    val list = MutableStateFlow(days.sortedByDescending { it.date })
    var next: Outcome<Unit> = Outcome.Done(Unit)
    var refreshes = 0
    val actions = mutableListOf<DayAction>()

    override val days: Flow<List<Day>> = list
    override suspend fun act(action: DayAction): List<Day> {
        actions += action
        return reduce(list.value.associateBy { it.date }, action, clock.instant()).also(::put)
    }
    override suspend fun settle(): List<Day> = settle(list.value, clock.instant()).also(::put)
    override suspend fun refresh() = next.also { refreshes++ }
    override suspend fun sendPending() = next

    private fun put(changed: List<Day>) {
        if (changed.isEmpty()) return
        val byDate = list.value.associateBy { it.date } + changed.associateBy { it.date }
        list.value = byDate.values.sortedByDescending { it.date }
    }
}

/** Effects that only remember what they were told. */
class FakeDayEffects : DayEffects {
    var days: List<Day> = emptyList()
    override suspend fun update(days: List<Day>, timedUp: List<Day>) {
        this.days = days
    }
}

/** A session in memory. */
class FakeSessionStore(token: String? = "tok") : SessionStore {
    override val token = MutableStateFlow(token)
    private var verifier: String? = null

    override fun currentToken() = token.value
    override fun save(token: String) {
        this.token.value = token
    }
    override fun clear() {
        token.value = null
    }
    override fun keepGoogleVerifier(verifier: String) {
        this.verifier = verifier
    }
    override fun takeGoogleVerifier(): String? = verifier.also { verifier = null }
}
