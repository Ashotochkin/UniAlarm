package org.unialarm.app.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import org.unialarm.app.R

internal enum class Destination(
    val route: String,
    @StringRes val title: Int,
    @DrawableRes val icon: Int,
) {
    HOME("home", R.string.nav_home, R.drawable.ic_home),
    SCHEDULE("schedule", R.string.nav_schedule, R.drawable.ic_schedule),
    ALARMS("alarms", R.string.nav_alarms, R.drawable.ic_alarm),
    MISC("misc", R.string.nav_misc, R.drawable.ic_misc),
    SETTINGS("settings", R.string.nav_settings, R.drawable.ic_settings),
    ;

    companion object {
        fun fromRoute(route: String?): Destination? = entries.find { it.route == route }
    }
}
