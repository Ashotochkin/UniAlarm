package org.unialarm.app

import android.app.Application
import androidx.room.Room
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import org.unialarm.app.core.database.RoomNativeAlarmStore
import org.unialarm.app.core.database.UniAlarmDatabase
import org.unialarm.app.core.network.DstuNetworkRouter
import org.unialarm.app.data.schedule.BrowseRepository
import org.unialarm.app.data.schedule.DstuBrowseSource
import org.unialarm.app.data.schedule.DstuScheduleSource
import org.unialarm.app.data.schedule.ScheduleRepository
import org.unialarm.app.data.settings.GroupPreferences
import org.unialarm.app.data.settings.ExternalAlarmPreferences
import org.unialarm.app.data.settings.AutomationPreferences
import org.unialarm.app.data.settings.AppearancePreferences
import org.unialarm.app.data.settings.SoundPreferences
import org.unialarm.app.data.settings.WakePreferences
import org.unialarm.app.data.settings.RoutingPreferences
import org.unialarm.app.domain.alarm.NativeAlarmCoordinator
import org.unialarm.app.platform.alarm.AndroidAlarmScheduler
import org.unialarm.app.platform.alarm.SystemClockGateway
import org.unialarm.app.platform.sync.StudySyncCoordinator
import java.time.Clock

class UniAlarmApplication : Application() {
    internal val clock: Clock = Clock.systemUTC()
    internal val database by lazy { Room.databaseBuilder(this, UniAlarmDatabase::class.java, "unialarm.db").build() }
    internal val routing by lazy { RoutingPreferences(this) }
    internal val network by lazy { DstuNetworkRouter(this, routing, clock) }
    internal val scheduleSource by lazy { DstuScheduleSource(network, clock) }
    internal val schedule by lazy { ScheduleRepository(scheduleSource, database, clock) }
    internal val browse by lazy { BrowseRepository(DstuBrowseSource(network, clock), database, clock) }
    internal val groups by lazy { GroupPreferences(this) }
    internal val wakeRules by lazy { WakePreferences(this) }
    internal val alarmSound by lazy { SoundPreferences(this) }
    internal val externalAlarmPreferences by lazy { ExternalAlarmPreferences(this) }
    internal val systemClock by lazy { SystemClockGateway(this) }
    internal val automation by lazy { AutomationPreferences(this) }
    internal val appearance by lazy { AppearancePreferences(this) }
    internal val studySync by lazy { StudySyncCoordinator(this) }
    internal val alarmScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    internal val alarmPlaybackFailed = MutableStateFlow(false)
    internal val alarmPlaying = MutableStateFlow(false)
    internal val alarmScheduler by lazy { AndroidAlarmScheduler(this) }
    internal val nativeAlarms by lazy { NativeAlarmCoordinator(RoomNativeAlarmStore(database, clock), alarmScheduler, clock) }
}
