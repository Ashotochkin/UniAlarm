# UniAlarm

UniAlarm is an independent Android app for Don State Technical University timetables and study alarms. It is not affiliated with DSTU or Samsung. [Russian README](README.md)

Search groups, open a day in the collapsible weekly timetable, and view cached timetables offline. Add ordered conditions for subjects, lesson numbers, and weekdays. Apply each condition to a date, week, or the whole calendar. Classic, Winter, and New Year palettes support light and dark modes.

Set multiple Moscow-time checks for the day before class. UniAlarm can schedule its own precise alarm or offer a calculated time for transfer to the system clock once the daily checks finish. Background sync and backup alarms are opt-in.

## Build

Install JDK 17, Android Platform 37.1, and Android Build Tools 36.0.0. The minimum supported SDK declared by the app is 26. [SDK setup](docs/DEVELOPMENT.md)

```bash
./gradlew test lint assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. [Development roadmap](docs/ROADMAP.md) · [Test instructions](docs/TESTING.md)

The source code is licensed under [Apache License 2.0](LICENSE). University timetable data and third-party trademarks are subject to their own terms.
