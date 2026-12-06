# UniAlarm

UniAlarm — независимое нативное Android-приложение для расписания ДГТУ и учебных будильников. В текущей debug-сборке доступны поиск групп, просмотр расписания на день и неделю, сохранённый кеш и расчёт пробуждения. Постановка через WorkManager, срабатывание при блокировке экрана и откладывание проверены на Galaxy S24 Plus.

[English](README.en.md)

В «Будильниках» можно открыть календарь или добавить условие по одному или нескольким предметам, номеру пары и дню недели. Условия действуют на выбранную дату, неделю или весь календарь. В недельном расписании карточки дней показывают диапазон времени и номера пар. При возвращении в приложение оно запрашивает свежее расписание. В разделе «Разное» можно открыть расписание звонков.

В «Настройках» доступен каталог из 34 тем с предпросмотром, избранным, светлым и тёмным вариантами. Классическая тема использует серый с зелёным. [Палитры для мобильных приложений](https://paletadecolores.org/ru/palitra-tsvetov-dlya-mobilnogo-prilozheniya.html)

Можно выбрать несколько часов проверки расписания накануне по Москве. При включённой автоматике предложение для системных часов появляется после всех проверок. Запрос передаётся по нажатию пользователя, затем пользователь проверяет сохранённый сигнал в системных часах. UniAlarm не связан с ДГТУ или Samsung. [Правила и повторные проверки](docs/ALARM_SYSTEM.md)

## Сборка и тестирование

Требуются JDK 17, Android SDK Platform 37.1 (`platforms/android-37.1`), SDK Build Tools 36.0.0 и доступ к репозиториям Gradle и Maven. Для работы с устройством нужны Android SDK Platform Tools. Минимальный API в manifest — 26 (Android 8.0). Инструкции по настройке SDK приведены в [DEVELOPMENT.md](docs/DEVELOPMENT.md).

```bash
./gradlew --version
./gradlew test lint assembleDebug
```

Файл сборки — [app-debug.apk](app/build/outputs/apk/debug/app-debug.apk), появляется после `assembleDebug`.

Для установки и Compose UI-тестов выберите тестовое устройство с включённым ADB. На время UI-тестов разблокируйте устройство и оставьте экран включённым.

```bash
adb devices -l
./gradlew connectedDebugAndroidTest
./gradlew installDebug
adb shell am start -n org.unialarm.app.debug/org.unialarm.app.MainActivity
```

## Документация

- [Техническое задание](SPECIFICATION.md) и [этапы реализации](docs/ROADMAP.md)
- [Архитектура](docs/ARCHITECTURE.md) и [архитектурные решения](docs/DECISIONS.md)
- [API расписания ДГТУ](docs/API_RESEARCH.md) и [совместимость с Samsung Clock](docs/SAMSUNG_COMPATIBILITY.md)
- [Собственный будильник и сценарии проверки](docs/ALARM_SYSTEM.md)
- [Данные и миграции](docs/DATABASE.md) и [тестирование](docs/TESTING.md)
- [Как участвовать](CONTRIBUTING.md) и [лицензия Apache 2.0](LICENSE)
