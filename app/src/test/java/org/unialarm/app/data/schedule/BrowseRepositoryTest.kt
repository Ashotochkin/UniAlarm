package org.unialarm.app.data.schedule

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.unialarm.app.core.database.UniAlarmDatabase
import org.unialarm.app.core.network.RouteProblem
import org.unialarm.app.core.network.classifyRouteFailure
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.ScheduleTarget
import org.unialarm.app.domain.schedule.TargetKey
import org.unialarm.app.domain.schedule.TargetKind
import org.unialarm.app.domain.schedule.TargetScheduleException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BrowseRepositoryTest {
    private val clock = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), ZoneOffset.UTC)
    private val monday = LocalDate.parse("2026-12-07")
    private val teacher = TargetKey(TargetKind.TEACHER, "2026-2027", 45)
    private val room = teacher.copy(kind = TargetKind.ROOM)
    private val server = MockWebServer()
    private val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), UniAlarmDatabase::class.java).build()
    private val source by lazy { source(dstuApi(server.url("/").toString())) }
    private val browse by lazy { BrowseRepository(source, db, clock) }

    @Before
    fun start() { server.start() }

    @After
    fun close() {
        db.close()
        server.close()
    }

    @Test
    fun directoriesSearchInCyrillicAndKeepEqualIdsSeparateAcrossTypesAndYears() = runBlocking {
        enqueue("""{"state":1,"data":[{"id":45,"name":"Учебный преподаватель","kaf":"Кафедра"}]}""")
        enqueue("""{"state":1,"data":[{"id":1,"name":""},{"id":45,"name":"Учебная аудитория"}]}""")
        enqueue("""{"state":1,"data":[{"id":45,"name":"Архивная аудитория"}]}""")
        browse.refreshCatalog(teacher.kind, teacher.year)
        browse.refreshCatalog(room.kind, room.year)
        browse.refreshCatalog(room.kind, "2025-2026")

        val savedTeacher = browse.search(teacher.kind, teacher.year, "  ПРЕПОДАВАТЕЛЬ ", false).first().single().target
        val savedRoom = browse.search(room.kind, room.year, " АУДИТОРИЯ ", false).first().single().target
        assertEquals(teacher, savedTeacher.key)
        assertEquals(room, savedRoom.key)
        assertEquals("Кафедра", savedTeacher.department)
        assertNull(savedRoom.department)

        browse.toggleFavorite(savedRoom)
        browse.recordVisit(savedTeacher)
        assertTrue(browse.search(room.kind, "2025-2026", "", true).first().single().favorite)
        val archived = browse.search(room.kind, "2025-2026", "", false).first().single()
        assertEquals(room.copy(year = "2025-2026"), archived.target.key)
        assertFalse(archived.favorite)
        assertEquals(listOf("2026-2027", "2025-2026"), browse.cachedYears.first())
        assertTrue(browse.search(teacher.kind, teacher.year, "", true).first().isEmpty())
        assertTrue(db.groups().search(teacher.year, "", false).first().isEmpty())
        assertEquals("/api/raspTeacherlist", server.takeRequest().url.encodedPath)
        val catalog = server.takeRequest().url
        assertEquals("/api/raspAudlist", catalog.encodedPath)
        assertEquals("2026-2027", catalog.queryParameter("year"))
        assertEquals("2025-2026", server.takeRequest().url.queryParameter("year"))
    }

    @Test
    fun teacherWeekPreservesItsGroupsAndQueriesCalendarOnTheSameRoute() = runBlocking {
        enqueue(week())
        enqueue(dates())
        val snapshot = source.week(teacher, null, monday)
        assertEquals(listOf("ТЕСТ-1", "ТЕСТ-2"), snapshot.lessons.map { it.groupName })
        assertEquals(setOf(monday.plusDays(1), monday.plusDays(2)), snapshot.verifiedEmptyDays)
        val request = server.takeRequest().url
        assertEquals("/api/Rasp", request.encodedPath)
        assertEquals("45", request.queryParameter("idTeacher"))
        assertEquals(monday.toString(), request.queryParameter("sdate"))
        assertNull(request.queryParameter("idAudLine"))
        assertNull(request.queryParameter("idGroup"))
        val calendar = server.takeRequest().url
        assertEquals("/api/GetRaspDates", calendar.encodedPath)
        assertEquals("45", calendar.queryParameter("idTeacher"))
        assertEquals(teacher.year, calendar.queryParameter("year"))
    }

    @Test
    fun roomKeepsTrustedWeekAfterUnknownRoomAndAmbiguousEmptyResponses() = runBlocking {
        enqueue(week(kind = TargetKind.ROOM))
        enqueue(dates())
        val target = browse.findById(room, monday)
        val original = browse.observeWeek(target, monday).first()
        assertEquals(2, original?.lessons?.size)
        assertNull(browse.observeWeek(ScheduleTarget(teacher, "Другой тип"), monday).first())

        enqueue(week(kind = TargetKind.ROOM, name = ""))
        val unknown = runCatching { browse.refreshWeek(room, monday, force = true) }.exceptionOrNull() as TargetScheduleException
        assertEquals(RouteProblem.UNKNOWN_TARGET, classifyRouteFailure(unknown))
        assertEquals(original, browse.observeWeek(target, monday).first())
        enqueue(week(kind = TargetKind.ROOM, empty = true))
        val empty = runCatching { browse.refreshWeek(room, monday, force = true) }.exceptionOrNull() as TargetScheduleException
        assertEquals(RouteProblem.AMBIGUOUS_EMPTY, classifyRouteFailure(empty))
        assertEquals(original, browse.observeWeek(target, monday).first())

        val request = server.takeRequest().url
        assertEquals("45", request.queryParameter("idAudLine"))
        assertNull(request.queryParameter("idTeacher"))
        assertEquals("45", server.takeRequest().url.queryParameter("idAudLine"))
    }

    @Test
    fun wrongTeacherRoomAndWeekAreRejectedBeforeCalendarLookup() = runBlocking {
        enqueue(week().replace("\"кодПреподавателя\":45", "\"кодПреподавателя\":46"))
        enqueue(week(kind = TargetKind.ROOM, name = "Другая аудитория"))
        enqueue(week().replace("2026-12-14T00:00:00", "2026-12-21T00:00:00"))
        suspend fun assertInvalid(key: TargetKey, known: ScheduleTarget? = null) {
            val error = runCatching { source.week(key, known, monday) }.exceptionOrNull() as ScheduleException
            assertEquals(ScheduleException.Reason.INVALID_RESPONSE, error.reason)
        }
        assertInvalid(teacher)
        assertInvalid(room, ScheduleTarget(room, "1-001"))
        assertInvalid(teacher)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun liveCatalogsAndWeekContractsWhenExplicitlyRequested() = runBlocking {
        assumeTrue(System.getenv("UNIALARM_VERIFY_LIVE_DSTU") == "1")
        val live = source(dstuApi())
        for (key in listOf(teacher.copy(id = 25195), room.copy(id = 341672735))) {
            val target = live.catalog(key.kind, key.year).single { it.key == key }
            val week = live.week(key, target, monday)
            assertFalse(week.lessons.isEmpty())
            assertTrue(week.lessons.all { it.start.toLocalDate() in monday..monday.plusDays(6) })
        }
    }

    private fun source(api: DstuApi) = DstuBrowseSource(object : DstuRequests {
        override suspend fun <T : Any> execute(block: suspend (DstuApi) -> T): T = block(api)
    }, clock)

    private fun enqueue(body: String) {
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build())
    }

    private fun week(
        kind: TargetKind = TargetKind.TEACHER,
        name: String = if (kind == TargetKind.ROOM) "1-001" else "Учебный преподаватель",
        empty: Boolean = false,
    ): String {
        val field = if (kind == TargetKind.ROOM) "aud" else "prepod"
        val lessons = if (empty) "[]" else listOf(lesson(1, monday), lesson(2, monday.plusDays(3))).joinToString(",", "[", "]")
        return """
            {"state":1,"data":{"info":{"year":"2026-2027","$field":{"name":"$name"},
                "date":"2026-12-07T00:00:00","lastDate":"2026-12-14T00:00:00"},"rasp":$lessons}}
        """.trimIndent()
    }

    private fun lesson(id: Int, day: LocalDate) = """
        {"код":$id,"кодПреподавателя":45,"кодПользователя":123,"кодГруппы":0,"группа":"ТЕСТ-$id","учебныйГод":"2026-2027",
         "дата":"${day}T00:00:00","датаНачала":"${day}T08:30:00","датаОкончания":"${day}T10:05:00",
         "начало":"08:30","конец":"10:05","номерЗанятия":1,"номерПодгруппы":0,"дисциплина":"Учебная дисциплина",
         "преподаватель":"Учебный преподаватель","аудитория":"1-001"}
    """.trimIndent()

    private fun dates() = """
        {"state":1,"data":{"dates":["2026-12-07","2026-12-10"],"minDate":"2026-12-07","maxDate":"2026-12-13"}}
    """.trimIndent()
}
