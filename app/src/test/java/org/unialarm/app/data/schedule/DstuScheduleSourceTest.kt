package org.unialarm.app.data.schedule

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.ScheduleException
import org.unialarm.app.domain.schedule.searchKey
import retrofit2.HttpException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class DstuScheduleSourceTest {
    private val server = MockWebServer()
    private val monday = LocalDate.parse("2026-11-30")
    private val key = GroupKey("2026-2027", 73349)
    private val clock = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC)
    private val source by lazy { DstuScheduleSource(dstuApi(server.url("/").toString()), clock) }

    @Before
    fun startServer() { server.start() }

    @After
    fun stopServer() { server.close() }

    @Test
    fun groupListPreservesIdentityAndNormalizesCyrillicSearch() = runBlocking {
        enqueue("""{"state":1,"data":{"years":["2025-2026","2026-2027"]}}""")
        enqueue("""{"state":1,"data":[{"id":73349,"name":"ВПР11","yearName":"2026-2027"}]}""")
        assertEquals(listOf(key.year, "2025-2026"), source.years())
        val group = source.groups(key.year).single()
        assertEquals(key, group.key)
        assertEquals(searchKey(group.name), searchKey(" ВПр11  "))
        assertEquals("ви 11", searchKey("ВИ\u00a0 11"))
        assertEquals("/api/Rasp/ListYears", server.takeRequest().url.encodedPath)
        assertEquals(key.year, server.takeRequest().url.queryParameter("year"))
    }

    @Test
    fun zeroGroupIdAndParallelLessonsRemainAndDuplicatesCollapse() = runBlocking {
        enqueue(week(listOf(lesson(1, 0), lesson(2, 73349), lesson(1, 0))))
        enqueue(datesJson)
        val result = source.week(key, monday)
        assertEquals(listOf(1L, 2L), result.lessons.map { it.sourceId })
        assertEquals(setOf(monday), result.lessons.map { it.start.toLocalDate() }.toSet())
        assertEquals(monday.plusDays(5), result.verifiedEmptyDays.maxOrNull())
        assertEquals(clock.instant(), result.receivedAt)
        assertNull(result.lessons.first().teacher)
        val request = server.takeRequest().url
        assertEquals("/api/Rasp", request.encodedPath)
        assertEquals(monday.toString(), request.queryParameter("sdate"))
        assertEquals("73349", request.queryParameter("idGroup"))
    }

    @Test
    fun emptyUnknownAndWrongWeekAreDistinctFailures() = runBlocking {
        enqueue(week(emptyList()))
        assertReason(ScheduleException.Reason.UNPUBLISHED_WEEK)
        enqueue(week(emptyList(), name = "null"))
        assertReason(ScheduleException.Reason.UNKNOWN_GROUP)
        enqueue(week(listOf(lesson(1, 73349))).replace("2026-11-30T00:00:00", "2026-12-07T00:00:00"))
        assertReason(ScheduleException.Reason.INVALID_RESPONSE)
        enqueue(week(listOf(lesson(1, 73350))))
        assertReason(ScheduleException.Reason.INVALID_RESPONSE)
    }

    @Test
    fun failedCalendarNeverConfirmsAnEmptyDay() = runBlocking {
        enqueue(week(listOf(lesson(1, 73349))))
        server.enqueue(MockResponse.Builder().code(503).build())
        assertTrue(source.week(key, monday).verifiedEmptyDays.isEmpty())
    }

    @Test
    fun httpErrorsAreDistinctFromBadApplicationState() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).build())
        try {
            source.week(key, monday)
            error("Expected HTTP 429")
        } catch (e: HttpException) {
            assertEquals(429, e.code())
        }
        enqueue("""{"state":-1,"data":null}""")
        assertReason(ScheduleException.Reason.INVALID_RESPONSE)
    }

    @Test
    fun liveDstuSmokeWhenExplicitlyRequested() = runBlocking {
        assumeTrue(System.getenv("UNIALARM_VERIFY_LIVE_DSTU") == "1")
        val live = DstuScheduleSource(dstuApi(), clock)
        val group = live.groups(key.year).single { it.key == key }
        assertEquals("ВПР11", group.name)
        assertTrue(live.week(key, monday).lessons.isNotEmpty())
        assertTrue(live.week(GroupKey(key.year, 73350), monday).lessons.any {
            it.start == monday.atTime(8, 30)
        })
    }

    private suspend fun assertReason(reason: ScheduleException.Reason) {
        try {
            source.week(key, monday)
            error("Expected $reason")
        } catch (e: ScheduleException) {
            assertEquals(reason, e.reason)
        }
    }

    private fun enqueue(body: String) {
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "application/json").body(body).build())
    }

    private fun lesson(id: Int, group: Int) = """
        {"код":$id,"кодГруппы":$group,"группа":"ВПР11","учебныйГод":"2026-2027",
         "дата":"2026-11-30T00:00:00","датаНачала":"2026-11-30T08:30:00","датаОкончания":"2026-11-30T10:05:00",
         "начало":"08:30","конец":"10:05","номерЗанятия":1,"номерПодгруппы":0,"дисциплина":"Учебная дисциплина",
         "преподаватель":null,"типНедели":14,"замена":true,"неизвестноеПоле":"значение"}
    """.trimIndent()

    private fun week(lessons: List<String>, name: String = "\"ВПР11\"") = """
        {"state":1,"data":{"info":{"group":{"groupID":73349,"name":$name,"year":"2026-2027"},
          "date":"2026-11-30T00:00:00","lastDate":"2026-12-07T00:00:00"},"rasp":${lessons.joinToString(",", "[", "]")}}}
    """.trimIndent()

    private val datesJson = """
        {"state":1,"data":{"dates":["2026-11-30","2026-12-07"],"minDate":"2026-11-30","maxDate":"2026-12-27"}}
    """.trimIndent()
}
