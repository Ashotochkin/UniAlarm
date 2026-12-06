# Окружение разработки

## Состояние на этапе 0, 6 декабря 2026 года

| Компонент | Фактический результат |
|---|---|
| Репозиторий | Git main без коммитов. На старте только `SPECIFICATION.md`, Gradle-проекта и Wrapper нет |
| ОС | Omarchy 4.0.6, Linux x86_64 |
| Java | `java` и `javac` в PATH — OpenJDK 27. Дополнительно установлен и запускается OpenJDK/Javac 17.0.21 в `/usr/lib/jvm/java-17-openjdk`. `JAVA_HOME` пуст |
| SDK | Найден в `$HOME/Android/Sdk`. `ANDROID_HOME` и `ANDROID_SDK_ROOT` пусты. `sdkmanager` и `avdmanager` находятся в `cmdline-tools/latest/bin` вне PATH |
| Установленные SDK-компоненты | `cmdline-tools/latest` 24.0.0, `platform-tools` 37.0.3, `build-tools/37.0.0` по выводу SDK CLI. Android Platform с `android.jar` отсутствует. У Build Tools 37 бинарник `aapt2` запускается, `zipalign`, `source.properties` и `package.xml` оказались пустыми |
| Доступность из каталога Google | В стабильном канале `platforms/android-37.0` с ревизией 2.0.0 и `build-tools/36.0.0` с ревизией 36.0.0. Имя `platforms/android-37` в проверенном каталоге отсутствовало |
| ADB | В PATH — системный ADB 1.0.41 из Android Tools 37.0.0p1. Бинарник SDK — Platform Tools 37.0.3. За пределами песочницы ADB видит по Wi-Fi авторизованный Galaxy S24 Plus. Модель, ОС и Clock проверены |
| Прочее | `curl` 8.23.0, `jq` 1.8.2, Python 3.14.8 и Git доступны. Глобальные `gradle` и `kotlinc` в PATH отсутствуют. Установленного эмулятора и доступного `/dev/kvm` в проверенной среде нет |

В песочнице публичный HTTPS через shell не разрешал DNS, сервер ADB не мог открыть локальный сокет, Android CLI не мог открыть свой lock-файл в пользовательском каталоге. Реальные GET-запросы, читающие ADB-команды и проверка каталога SDK выполнены с разрешённым выходом из песочницы. Переподключение к телефону, установка пакетов и изменение настроек на этапе 0 не понадобились.

## Сборочная связка этапа 1

- `minSdk=26`, `targetSdk=37` и платформа компиляции 37.1. Изначально установили Platform 37.0, затем `checkDebugAarMetadata` выявила требование Compose 1.13.1 к 37.1. Установлены Platform 37.1 из stable-канала и рабочие Build Tools 36.0.0. Поведение target 37 для фонового звука входит в критерии допуска собственного будильника. [Настройки SDK проекта](https://developer.android.com/build#android-sdk-settings) · [Изменения target 37](https://developer.android.com/about/versions/17/behavior-changes-17)
- Связка этапа — AGP 9.5.3, Gradle 9.6.1, JDK 17, встроенный Kotlin и Compose Compiler 2.4.21, Compose BOM 2026.12.00, Activity Compose 1.13.0 и Navigation Compose 2.10.2. Версии закреплены в [Version Catalog](../gradle/libs.versions.toml). Room/KSP и serialization будут добавлены вместе с сетевым слоем и базой. [AGP 9.5](https://developer.android.com/build/releases/agp-9-5-0-release-notes) · [Встроенный Kotlin в AGP](https://developer.android.com/build/migrate-to-built-in-kotlin) · [Compose BOM](https://developer.android.com/develop/ui/compose/bom)
- Wrapper сгенерирован официальным Gradle 9.6.1 после сверки SHA-256 дистрибутива. В `distributionSha256Sum` зафиксировано `9c0f7faeeb306cb14e4279a3e084ca6b596894089a0638e68a07c945a32c9e14`. SHA-256 сгенерированного JAR совпал с опубликованным `497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7`. [Контрольные суммы Gradle](https://gradle.org/release-checksums/)

## Подготовка SDK и запуск

Установите JDK 17 из доверенного репозитория операционной системы и задайте `JAVA_HOME` по фактическому пути. Ниже приведён пример для Linux с JDK 17, уже установленным по пути Arch Linux. Android CLI доступен из официальных Android Command-line Tools. [Android CLI](https://developer.android.com/tools/agents/android-cli)

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk
export ANDROID_HOME="$HOME/Android/Sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$PATH"
java -version
android --sdk="$ANDROID_HOME" sdk list
android --sdk="$ANDROID_HOME" sdk list --all 'platforms/android-37.1'
```

```bash
android --sdk="$ANDROID_HOME" sdk install 'platforms/android-37.1' 'build-tools/36.0.0' platform-tools
test -s "$ANDROID_HOME/platforms/android-37.1/android.jar"
test -s "$ANDROID_HOME/build-tools/36.0.0/zipalign"
./gradlew --version
./gradlew test lint assembleDebug
```

`sdkmanager --list_installed` в проверенной версии перенаправляет на новый Android CLI. Эти команды рассчитаны на пользовательский SDK и сборку из терминала. Для установки и запуска UI-тестов на разрешённом устройстве см. [README](../README.md). [Android SDK Command-line Tools](https://developer.android.com/tools) · [Android CLI SDK install](https://developer.android.com/tools/agents/android-cli/commands/sdk_install)

## Проверки этапа 1

| Проверка | Результат |
|---|---|
| `./gradlew --version` | Gradle 9.6.1, JDK 17.0.21 |
| `./gradlew test` | Два успешных JVM-теста сопоставления маршрутов |
| `./gradlew lint` | Нет ошибок. В отчёте остаются уведомления Lint о более новых Gradle и Kotlin. Зафиксированные версии проверены вместе с AGP 9.5.3 |
| `./gradlew assembleDebug assembleDebugAndroidTest` | Собраны приложение и тестовый APK. Проверены выравнивание и подпись APK приложения |
| `./gradlew installDebug` и `adb shell am start -W` | Debug APK установлен, `MainActivity` стартовала на Galaxy S24 Plus `SM-S926B`, Android 17 (API 37), One UI 9 |
| `./gradlew connectedDebugAndroidTest` | Три успешных теста. Проверены стартовая вкладка, переключение всех вкладок, «Назад» и восстановление выбора при пересоздании Activity. Первую попытку прервала блокировка экрана, поэтому для повтора владелец разблокировал телефон |

На этапе 1 проверили навигацию в приложении. Тестовый раннер удаляет установленный на время теста экземпляр приложения. Чтобы после тестов оставить сборку на устройстве, выполните `installDebug` отдельной командой после `connectedDebugAndroidTest`.

## Локальная проверка после этапов 2–4

- `./gradlew test lint assembleDebug assembleDebugAndroidTest` завершились успешно. Обычный прогон включает 20 успешных тестов и один пропущенный живой тест. Последний отдельно прошёл на этапе 2 с `UNIALARM_VERIFY_LIVE_DSTU=1`. Android Lint не обнаружил ошибок и оставил предупреждения о более новых версиях зависимостей.
- Room проверен локально через Robolectric с API 34. Схемы версий 1 и 2 экспортированы в `app/schemas`, миграция сохраняет группу и позволяет записать и восстановить актуальную ревизию будильника.
- APK приложения находится в `app/build/outputs/apk/debug/app-debug.apk`. На Galaxy его установили обновлением без сброса данных. Через `adb shell am instrument` прошли четыре экранных теста, включая показ предупреждения при выключенном точном доступе.
- После включения владельцем доступа прошёл [отдельный аппаратный тест постановки и отмены](ALARM_SYSTEM.md#проверка-на-смартфоне). Он запускается явным аргументом `unialarmVerifyScheduling=true`. По завершении активных будильников UniAlarm на телефоне не осталось.

## Финальная сборка MVP 0.1.0-dev

Debug-сборка приложения и тестовый APK собраны 6 декабря 2026 года. `zipalign` подтвердил выравнивание APK, `apksigner` — подпись v2. Package ID `org.unialarm.app.debug`, min API 26, target API 37. Итоговый прогон, включая реальные запросы и тесты на Galaxy, описан в [TESTING.md](TESTING.md#результаты-проверки-mvp).

WorkManager закреплён на 2.11.2. На 2.12.0 анализ Lint завершился внутренней ошибкой FIR при проверке API. Полная сборка с 2.11.2 проходит. Для будущего релиза используется `org.unialarm.app` и отдельная release-подпись. Ключ и пароли хранятся вне репозитория. Версии релизов следуют [Semantic Versioning](https://semver.org/).

## Иконка приложения и CI

Исходник иконки хранится в [app/artwork/launcher](../app/artwork/launcher). Адаптивная иконка Android использует цветной PNG из SVG и монохромную маску его обводки, оба в `app/src/main/res/drawable-nodpi`. Они подготовлены в размере 432×432.

GitHub Actions запускает JVM-тесты, Android Lint и сборку APK при отправке в `main` и при pull request. Первоначальный прогон 0.2.1 получил HTTP 429 от Maven Central при загрузке Android-образа для Robolectric. Для этих загрузок в CI используется зеркало Maven Central, указанное в документации Google Cloud. Обычная локальная сборка сохраняет исходный репозиторий. [Настройка Robolectric](https://robolectric.org/configuring/) · [Зеркало Maven Central](https://docs.cloud.google.com/docs/buildpacks/java#google-cloud-hosted-maven-central-mirror)
