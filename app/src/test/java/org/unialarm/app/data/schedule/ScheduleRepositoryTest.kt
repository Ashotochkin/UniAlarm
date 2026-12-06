package org.unialarm.app.data.schedule

import android.app.Application
import android.content.Context
import androidx.room.Room
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.unialarm.app.core.database.UniAlarmDatabase
import org.unialarm.app.core.database.RoomNativeAlarmStore
import org.unialarm.app.core.network.NetworkDiagnostics
import org.unialarm.app.core.network.NetworkFallbackExecutor
import org.unialarm.app.core.network.Route
import org.unialarm.app.core.network.RouteKind
import org.unialarm.app.core.network.RoutePlan
import org.unialarm.app.core.network.RoutingMode
import org.unialarm.app.domain.alarm.AlarmPhase
import org.unialarm.app.domain.alarm.AlarmSound
import org.unialarm.app.domain.alarm.NativeAlarm
import org.unialarm.app.domain.alarm.StudyAlarmChange
import org.unialarm.app.domain.alarm.AutomationOptions
import org.unialarm.app.domain.alarm.WakePlanner
import org.unialarm.app.domain.alarm.WakeResult
import org.unialarm.app.domain.alarm.WakeRule
import org.unialarm.app.domain.alarm.studyAlarmChange
import org.unialarm.app.domain.schedule.GroupKey
import org.unialarm.app.domain.schedule.searchKey
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ScheduleRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val clock = Clock.fixed(Instant.parse("2026-12-05T12:00:00Z"), ZoneOffset.UTC)
    private val day = LocalDate.parse("2026-11-30")
    private val key = GroupKey("2026-2027", 73349)
    private val api = TestApi()
    private var db = database()

    @After
    fun closeDatabase() {
        db.close()
        context.deleteDatabase("schedule-test.db")
    }

    @Test
    fun schedulePersistsAcrossReopenAndFailedRefreshDoesNotReplaceIt() = runBlocking {
        repository().refreshWeek(key, day)
        db.close()
        db = database()

        val repo = repository()
        val original = repo.observeWeek(key, day).first()
        assertNotNull(original)
        assertEquals(1, original?.lessons?.size)
        api.offline = true
        assertTrue(runCatching { repo.refreshWeek(key, day, force = true) }.exceptionOrNull() is IOException)
        assertEquals(original, repo.observeWeek(key, day).first())
    }

    @Test
    fun overlappingForcedRefreshesShareOneSuccessfulRequest() = runBlocking {
        val repo = repository()
        val gate = CompletableDeferred<Unit>()
        api.requestGate = gate
        val first = async { repo.refreshWeek(key, day, force = true) }
        api.requestStarted.await()
        val second = async(start = CoroutineStart.UNDISPATCHED) { repo.refreshWeek(key, day, force = true) }
        gate.complete(Unit)
        assertEquals(first.await(), second.await())
        assertEquals(1, api.scheduleRequests)
    }

    @Test
    fun failedDirectAndVpnRequestsKeepTheLastValidatedSnapshot() = runBlocking {
        val executor = NetworkFallbackExecutor(NetworkDiagnostics())
        val routes = listOf(Route("direct", RouteKind.DIRECT, true), Route("vpn", RouteKind.VPN, true))
        val source = DstuScheduleSource(object : DstuRequests {
            override suspend fun <T : Any> execute(block: suspend (DstuApi) -> T): T =
                executor.run(RoutingMode.DIRECT_FIRST, RoutePlan(routes), { routes }) { _, _ -> block(api) }
        }, clock)
        val repo = ScheduleRepository(source, db, clock)
        repo.refreshWeek(key, day, force = true)
        val original = repo.observeWeek(key, day).first()
        api.offline = true
        assertTrue(runCatching { repo.refreshWeek(key, day, force = true) }.exceptionOrNull() is IOException)
        assertEquals(3, api.scheduleRequests)
        assertEquals(original, repo.observeWeek(key, day).first())
    }

    @Test
    fun subjectSuggestionsUseCachedWeeksForTheRequestedGroupOnly() = runBlocking {
        val repo = repository()
        api.subject = "Математика"
        repo.refreshWeek(key, day, force = true)
        api.subject = "  математика  "
        repo.refreshWeek(key, day.plusWeeks(1), force = true)
        api.subject = "История"
        repo.refreshWeek(key, day.plusWeeks(2), force = true)
        api.subject = "Другая группа"
        repo.refreshWeek(key.copy(id = 123), day, force = true)
        assertEquals(setOf("история", "математика"), repo.observeSubjects(key).first()
            .map(::searchKey).toSet())
    }

    @Test
    fun newestVerifiedResponseCanRemoveFirstLessonAndShiftANearbyAutomaticAlarm() = runBlocking {
        val now = day.atTime(3, 0).toInstant(ZoneOffset.UTC)
        val repo = repository()
        api.lessonStarts = listOf("08:30:00", "10:15:00")
        repo.refreshWeek(key, day, force = true)
        val planner = WakePlanner(Clock.fixed(now, ZoneOffset.UTC))
        fun wake(week: org.unialarm.app.domain.schedule.ScheduleWeek?) =
            planner.calculate(day, key, null, week, WakeRule.Relative(100)) as WakeResult.Ready
        val before = wake(repo.observeWeek(key, day).first())
        val armed = NativeAlarm("study/$day", "first", before.instant, AlarmSound(), AlarmPhase.ARMED, automatic = true)

        api.lessonStarts = listOf("10:15:00")
        api.publication = "2026-12-07T01:00:00"
        repo.refreshWeek(key, day, force = true)
        val after = wake(repo.observeWeek(key, day).first())
        assertEquals(LocalTime.of(10, 15), after.firstLessons.single().start.toLocalTime())
        assertEquals(StudyAlarmChange.Set(after.instant), studyAlarmChange(armed, after, AutomationOptions(), now,
            refreshed = true, replaceNearAlarm = true))

        api.lessonStarts = listOf("08:30:00", "10:15:00")
        api.publication = "2026-12-07T00:00:00"
        assertTrue(runCatching { repo.refreshWeek(key, day, force = true) }.isFailure)
        assertEquals(after, wake(repo.observeWeek(key, day).first()))
    }

    @Test
    fun groupSearchAndHistorySurviveCatalogReplacement() = runBlocking {
        val repo = repository()
        repo.refreshCatalog(key.year)
        val main = repo.search(key.year, " вПр ", false).first().single().group
        assertEquals(key, main.key)
        repo.toggleFavorite(main)
        val other = repo.search(key.year, "ви", false).first().single().group
        repo.recordVisit(other)
        api.catalog = listOf(GroupDto(76123, "ВПР11", key.year))
        repo.refreshCatalog(key.year, force = true)

        assertEquals(key, repo.search(key.year, "", true).first().single().group.key)
        assertEquals(other.key, repo.search(key.year, "", false).first().first().group.key)
        assertEquals(setOf(73349L, 76123L), repo.search(key.year, "ВПР", false).first().map { it.group.key.id }.toSet())
    }

    @Test
    fun databaseUpgradeKeepsGroupsAndLatestAlarmRevisionSurvivesReopen() = runBlocking {
        db.close()
        val schema = checkNotNull(
            javaClass.getResourceAsStream("/org.unialarm.app.core.database.UniAlarmDatabase/1.json"),
        ).bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        context.openOrCreateDatabase("schedule-test.db", Context.MODE_PRIVATE, null).use { sql ->
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                sql.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                val indices = entity.optJSONArray("indices")
                if (indices != null) {
                    for (j in 0 until indices.length()) {
                        sql.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", entity.getString("tableName")))
                    }
                }
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sql.execSQL(setup.getString(i))
            sql.execSQL(
                "INSERT INTO groups(groupKey, source, year, sourceId, name, nameKey, listed) VALUES (?, ?, ?, ?, ?, ?, 1)",
                arrayOf<Any>(key.storageKey, key.source, key.year, key.id, "ВПР11", "впр11"),
            )
            sql.version = 1
        }
        db = database()
        assertEquals("ВПР11", repository().group(key).first()?.name)
        val store = RoomNativeAlarmStore(db)
        val alarm = NativeAlarm("test", "one", clock.instant().plusSeconds(120), AlarmSound(), AlarmPhase.STAGED)
        store.stage(alarm)
        store.activate(alarm)
        val next = alarm.copy(revision = "two", at = alarm.at.plusSeconds(60))
        store.stage(next)
        store.activate(next)
        db.close()
        db = database()
        assertEquals(next.copy(phase = AlarmPhase.ARMED), RoomNativeAlarmStore(db).all().single())
        assertEquals("ВПР11", repository().group(key).first()?.name)
        assertEquals(2, db.alarms().history().first().size)
    }

    private fun database() = Room.databaseBuilder(context, UniAlarmDatabase::class.java, "schedule-test.db").build()

    private fun repository() = ScheduleRepository(DstuScheduleSource(api, clock), db, clock)

    private class TestApi : DstuApi {
        override suspend fun teachers(year: String): Envelope<List<TargetDto>> = error("Unexpected teacher catalog")
        override suspend fun rooms(year: String): Envelope<List<TargetDto>> = error("Unexpected room catalog")
        override suspend fun targetSchedule(teacher: Long?, room: Long?, monday: String, year: String): Envelope<TargetWeekDto> =
            error("Unexpected teacher or room schedule")
        override suspend fun targetDates(teacher: Long?, room: Long?, year: String): Envelope<DatesDto> =
            error("Unexpected teacher or room dates")
        val requestStarted = CompletableDeferred<Unit>()
        var requestGate: CompletableDeferred<Unit>? = null
        var scheduleRequests = 0
        var offline = false
        var lessonStarts = listOf("08:30:00")
        var subject = "Тестовое занятие"
        var publication = "2026-12-07T00:00:00"
        var catalog = listOf(GroupDto(73349, "ВПР11", "2026-2027"), GroupDto(73350, "ВИ11", "2026-2027"))
        override suspend fun years() = Envelope(1, YearsDto(listOf("2026-2027")))
        override suspend fun groups(year: String) = Envelope(1, catalog)

        override suspend fun schedule(id: Long, monday: String, year: String): Envelope<WeekDto> {
            scheduleRequests++
            requestStarted.complete(Unit)
            requestGate?.await()
            if (offline) throw IOException("offline test")
            return Envelope(
                1,
                WeekDto(
                    WeekInfoDto(
                        GroupInfoDto(id, "ВПР11", year), date = "${monday}T00:00:00",
                        lastDate = "${LocalDate.parse(monday).plusDays(7)}T00:00:00", dateUploadingRasp = publication,
                    ),
                    lessonStarts.map { start ->
                        LessonDto(
                            id = if (start == "08:30:00") 1 else 2, groupId = id, day = "${monday}T00:00:00", start = "${monday}T$start",
                            end = "${monday}T${LocalTime.parse(start).plusMinutes(90)}", subject = subject, subgroup = 0,
                        )
                    },
                ),
            )
        }

        override suspend fun dates(id: Long, year: String) =
            Envelope(1, DatesDto(listOf("2026-11-30"), "2026-11-30", "2026-12-01"))
    }
}
