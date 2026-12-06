package org.unialarm.app.feature.schedule

import org.unialarm.app.R
import org.unialarm.app.data.schedule.GroupMatch
import org.unialarm.app.data.schedule.TargetMatch
import org.unialarm.app.domain.schedule.TargetKind

internal enum class ScheduleSearchMode(
    val title: Int,
    val hint: Int,
    val kindLabel: Int,
    val targetKind: TargetKind? = null,
) {
    GROUP(R.string.schedule_find_group, R.string.schedule_search_hint, R.string.schedule_kind_group),
    TEACHER(R.string.schedule_find_teacher, R.string.schedule_search_teacher, R.string.schedule_kind_teacher, TargetKind.TEACHER),
    ROOM(R.string.schedule_find_room, R.string.schedule_search_room, R.string.schedule_kind_room, TargetKind.ROOM),
    ALL(R.string.schedule_find_all, R.string.schedule_search_all, R.string.schedule_find_all);

    val sources: List<ScheduleSearchMode> get() = if (this == ALL) individual else listOf(this)

    companion object {
        val individual = listOf(GROUP, TEACHER, ROOM)

        fun forTarget(kind: TargetKind) = individual.first { it.targetKind == kind }
    }
}

internal sealed interface SearchMatch {
    val key: String
    val name: String
    val details: String
    val mode: ScheduleSearchMode
    val favorite: Boolean

    data class Group(val match: GroupMatch) : SearchMatch {
        val group get() = match.group
        override val key get() = group.key.storageKey
        override val name get() = group.name
        override val details get() = listOfNotNull(group.faculty, group.key.year, group.key.id.toString()).joinToString(" · ")
        override val mode get() = ScheduleSearchMode.GROUP
        override val favorite get() = match.favorite
    }

    data class Target(val match: TargetMatch) : SearchMatch {
        val target get() = match.target
        override val key get() = target.key.storageKey
        override val name get() = target.name
        override val details get() = listOfNotNull(target.department, target.key.year, target.key.id.toString()).joinToString(" · ")
        override val mode get() = ScheduleSearchMode.forTarget(target.key.kind)
        override val favorite get() = match.favorite
    }
}
