package com.rudnam.thirty.core.data

import androidx.core.os.LocaleListCompat
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.rudnam.thirty.core.database.ThirtyDatabase
import com.rudnam.thirty.core.database.asEntity
import com.rudnam.thirty.core.model.Day
import com.rudnam.thirty.core.model.DayAction
import com.rudnam.thirty.core.model.Moment
import com.rudnam.thirty.core.model.SESSION_MS
import com.rudnam.thirty.core.model.Status
import com.rudnam.thirty.core.model.When
import com.rudnam.thirty.core.network.AuthInterceptor
import com.rudnam.thirty.core.network.ThirtyNetwork
import com.rudnam.thirty.core.testing.FakeSessionStore
import com.rudnam.thirty.core.testing.TestClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.time.Instant
import java.time.LocalDate

/** The days against a mock server and an in-memory database: the outbox, sync, and adopting the server's newer copy. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineFirstDaysRepositoryTest {
    private val server = MockWebServer()
    private lateinit var db: ThirtyDatabase
    private val session = FakeSessionStore()
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true; encodeDefaults = true }
    private val clock = TestClock(Instant.parse("2026-12-06T10:00:00Z"))
    private val date = LocalDate.parse("2026-12-06")
    private var scheduled = 0
    private val scheduler = object : OutboxScheduler {
        override fun schedule() {
            scheduled++
        }
    }

    /** What the effects were last told. */
    private var effected: List<Day>? = null
    private var timedUp: List<Day> = emptyList()
    private val effects = object : DayEffects {
        override suspend fun update(days: List<Day>, timedUp: List<Day>) {
            effected = days
            this@OfflineFirstDaysRepositoryTest.timedUp = timedUp
        }
    }

    @Before
    fun setUp() {
        server.start()
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ThirtyDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
        server.close()
    }

    private fun network(base: String): ThirtyNetwork {
        val client = OkHttpClient.Builder().addInterceptor(AuthInterceptor(session) { LocaleListCompat.forLanguageTags("en") }).build()
        val retrofit = Retrofit.Builder().baseUrl(base).client(client).addConverterFactory(json.asConverterFactory("application/json".toMediaType())).build()
        return ThirtyNetwork(retrofit, json)
    }

    /** The days, through the mock server, or [offline] through a port nothing listens on. */
    private fun repo(offline: Boolean = false) = OfflineFirstDaysRepository(
        network(if (offline) "http://127.0.0.1:1/" else server.url("/").toString()),
        db.days(),
        scheduler,
        effects,
        clock,
        UnconfinedTestDispatcher(),
    )

    private fun answer(code: Int = 200, body: String = "") = server.enqueue(MockResponse.Builder().code(code).body(body).build())

    private fun day(date: String, target: String, status: String, updated: String, extra: String = "") =
        """{"date":"$date","target":"$target","at":"","status":"$status","elapsed_ms":0,"run_started_at":null,"rolled_from":null,"completed_at":null,"line":""$extra,"updated_at":"$updated"}"""

    @Test
    fun `offline, a choice is kept at once and waits in the outbox, then goes whole when there's a connection`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Call Lola", When.At(Moment.AfterWork)))
        val kept = repo(offline = true).days.first().single()
        assertEquals("Call Lola", kept.target)
        assertEquals(1, scheduled)
        assertEquals(listOf(kept), effected)
        assertEquals(listOf("2026-12-06"), db.days().outbox().map { it.date })

        answer(body = day("2026-12-06", "Call Lola", "set", "2026-12-06T10:00:00Z", ""","at":"after_work""""))
        assertEquals(Outcome.Done(Unit), repo().sendPending())
        val put = server.takeRequest()
        assertEquals("PUT", put.method)
        assertEquals("/api/days/2026-12-06", put.url.encodedPath)
        assertEquals("Bearer tok", put.headers["Authorization"])
        val body = json.parseToJsonElement(put.body!!.utf8()).jsonObject
        assertEquals("Call Lola", body["target"]?.jsonPrimitive?.content)
        assertEquals("after_work", body["at"]?.jsonPrimitive?.content)
        assertEquals("set", body["status"]?.jsonPrimitive?.content)
        assertEquals("2026-12-06T10:00:00Z", body["updated_at"]?.jsonPrimitive?.content)
        // Nothing that isn't set is sent: the server reads it as null.
        assertFalse("run_started_at" in body)
        assertTrue(db.days().outbox().isEmpty())
    }

    @Test
    fun `a session runs from run_started_at, and every change goes out at once online`() = runTest {
        val days = repo()
        answer(body = day("2026-12-06", "Sketch", "set", "2026-12-06T10:00:00Z"))
        days.act(DayAction.Choose(date, "Sketch"))
        server.takeRequest()

        clock.advance(minutes = 1)
        answer(body = day("2026-12-06", "Sketch", "running", "2026-12-06T10:01:00Z", ""","run_started_at":"2026-12-06T10:01:00Z""""))
        days.act(DayAction.Start(date))
        val started = json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals("running", started["status"]?.jsonPrimitive?.content)
        assertEquals("2026-12-06T10:01:00Z", started["run_started_at"]?.jsonPrimitive?.content)
        assertEquals(Status.Running, days.days.first().single().status)
        assertEquals(0, scheduled)
    }

    @Test
    fun `when the server's copy is newer, the phone adopts it`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Walk"))
        // Meanwhile it was begun on another device.
        answer(body = day("2026-12-06", "Walk, no phone", "running", "2026-12-06T10:05:00Z", ""","run_started_at":"2026-12-06T10:05:00Z""""))
        assertEquals(Outcome.Done(Unit), repo().sendPending())
        val now = repo().days.first().single()
        assertEquals("Walk, no phone", now.target)
        assertEquals(Status.Running, now.status)
        assertEquals(Instant.parse("2026-12-06T10:05:00Z"), now.runStartedAt)
        assertEquals(Status.Running, effected?.single()?.status)
        assertTrue(db.days().outbox().isEmpty())
    }

    @Test
    fun `a day changed again while it was on its way stays queued, and the server's older echo doesn't undo it`() = runTest {
        val first = Day(date, "Read", updatedAt = Instant.parse("2026-12-06T10:00:00Z"))
        val second = first.copy(target = "Read 30 pages", updatedAt = Instant.parse("2026-12-06T10:00:05Z"))
        db.days().save(listOf(second.asEntity()), 0)
        db.days().sent(first.asEntity(), first.asEntity())
        assertEquals("Read 30 pages", repo().days.first().single().target)
        assertEquals(listOf("2026-12-06"), db.days().outbox().map { it.date })
    }

    @Test
    fun `refresh sends first, then reads what changed since the cursor it was given`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Guitar"))
        answer(body = day("2026-12-06", "Guitar", "set", "2026-12-06T10:00:00Z"))
        answer(
            body = """{"days":[
                ${day("2026-12-04", "Sketched the balcony plants", "done", "2026-12-04T20:00:00+09:00", ""","elapsed_ms":1800000,"line":"First drawing in two years.","unknown":1""")},
                ${day("2026-12-03", "From a newer app", "levitating", "2026-12-03T20:00:00Z")}
            ],"cursor":42}""",
        )
        assertEquals(Outcome.Done(Unit), repo().refresh())
        assertEquals("PUT", server.takeRequest().method)
        val get = server.takeRequest()
        assertEquals("/api/days", get.url.encodedPath)
        assertNull(get.url.queryParameter("since"))

        val kept = repo().days.first()
        assertEquals(listOf("2026-12-06", "2026-12-04"), kept.map { it.date.toString() })
        assertEquals("First drawing in two years.", kept[1].line)
        assertEquals(SESSION_MS, kept[1].elapsedMs)
        assertEquals(42L, db.days().cursor())

        answer(body = """{"days":[],"cursor":42}""")
        repo().refresh()
        assertEquals("42", server.takeRequest().url.queryParameter("since"))
    }

    @Test
    fun `an older copy from the server doesn't replace a change waiting to go, and a newer one does`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Mine"))
        db.days().received(
            listOf(Day(date, "Older", updatedAt = Instant.parse("2026-12-06T09:00:00Z")).asEntity()),
            cursor = 1,
        )
        assertEquals("Mine", repo().days.first().single().target)
        assertEquals(1, db.days().outbox().size)

        db.days().received(
            listOf(Day(date, "Newer", updatedAt = Instant.parse("2026-12-06T11:00:00Z")).asEntity()),
            cursor = 2,
        )
        assertEquals("Newer", repo().days.first().single().target)
        assertTrue(db.days().outbox().isEmpty())
    }

    @Test
    fun `a run that reached thirty minutes settles to time up, and the effects hear it`() = runTest {
        val days = repo(offline = true)
        days.act(DayAction.Choose(date, "Read"))
        days.act(DayAction.Start(date))
        clock.advance(minutes = 29)
        assertTrue(days.settle().isEmpty())
        clock.advance(minutes = 2)
        val up = days.settle().single()
        assertEquals(Status.TimeUp, up.status)
        assertEquals(listOf(up), timedUp)
        assertEquals(Status.TimeUp, days.days.first().single().status)
        assertNull(days.days.first().single().runStartedAt)
    }

    @Test
    fun `moving to tomorrow queues both days`() = runTest {
        val days = repo(offline = true)
        days.act(DayAction.Choose(date, "Call Lola"))
        days.act(DayAction.Rollover(date))
        assertEquals(listOf("2026-12-06", "2026-12-07"), db.days().outbox().map { it.date }.sorted())
    }

    @Test
    fun `a session the server has ended stops the sending and signs out`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Walk"))
        answer(401, """{"error":"session expired; sign in again"}""")
        assertEquals(Outcome.SignedOut, repo().sendPending())
        assertEquals(null, session.currentToken())
        assertEquals(1, db.days().outbox().size)
    }

    @Test
    fun `a refused day waits with why, and goes again once it changes`() = runTest {
        repo(offline = true).act(DayAction.Choose(date, "Walk"))
        answer(400, """{"error":"unknown status"}""")
        assertEquals(Outcome.Done(Unit), repo().sendPending())
        assertEquals("unknown status", db.days().outbox().single().error)
        assertEquals(Outcome.Done(Unit), repo().sendPending())
        assertEquals(1, server.requestCount)

        answer(body = day("2026-12-06", "Walk, no phone", "set", "2026-12-06T10:00:00Z"))
        repo().act(DayAction.Choose(date, "Walk, no phone"))
        assertEquals(2, server.requestCount)
        assertTrue(db.days().outbox().isEmpty())
    }
}
