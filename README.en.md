# UniAlarm

UniAlarm is an independent Android app for Don State Technical University timetables and study alarms. It is not affiliated with DSTU or Samsung. [Russian README](README.md)

Search groups, teachers, and classrooms separately or together in Global Search. Browse days and collapsible weeks, pin favorites, and view cached timetables offline. The app refreshes the schedule on return to the foreground. Add ordered alarm conditions for subjects, lesson numbers, and weekdays in the primary group's timetable. Apply each condition to a date, week, or the whole calendar. Use the calendar to select a wake-up date, or open the bell schedule in the Misc tab.

Preview and favorite any of the 34 palettes in light and dark modes. Gray with green is the Classic palette. [Mobile App Color Palettes](https://paletadecolores.org/en/mobile-app-color-palette.html)

Set multiple Moscow-time checks for the day before class. UniAlarm can schedule its own precise alarm or offer a calculated time for transfer to the system clock once the daily checks finish. Background sync and backup alarms are opt-in.

## Build

Install JDK 17, Android Platform 37.1, and Android Build Tools 36.0.0. The minimum supported SDK declared by the app is 26. [SDK setup](docs/DEVELOPMENT.md)

```bash
./gradlew test lint assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. [Development roadmap](docs/ROADMAP.md) · [Test instructions](docs/TESTING.md)

The source code is licensed under [Apache License 2.0](LICENSE). University timetable data and third-party trademarks are subject to their own terms.
