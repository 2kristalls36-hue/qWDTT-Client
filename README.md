<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/brand/readme-banner-dark.svg">
  <img src="docs/brand/readme-banner.svg" alt="qWDTT Client">
</picture>

**qWDTT Client** — приложение для подключения к серверу [qWDTT](https://github.com/SpaceNeuroX/proxy-turn-vk-android) на Android 8.0 и новее.

## Интерфейс

<p align="center">
  <img src="docs/screenshots/home-dark-max.png" width="200" alt="Подключение в режиме «Максимальный»">
  <img src="docs/screenshots/home-light.png" width="200" alt="Режим «Сбалансированный» без подключения">
  <img src="docs/screenshots/traffic-dark.png" width="200" alt="Трафик за сеанс">
  <img src="docs/screenshots/whitelists-light.png" width="200" alt="Белые списки в мобильной сети">
</p>
<p align="center">
  <img src="docs/screenshots/profiles-light.png" width="200" alt="Профили подключения">
  <img src="docs/screenshots/settings-dark.png" width="200" alt="Настройки интерфейса и обновлений">
  <img src="docs/screenshots/simple-dark.png" width="200" alt="Упрощённый интерфейс в режиме «Стабильный»">
</p>

## Возможности

- По умолчанию подключение проходит через VK Teams. Аккаунт VK не требуется.
- Доступны три режима подключения — «Стабильный», «Сбалансированный» и «Максимальный».
- Показатели «Пинг», «Время» и «Трафик» открывают подробные сведения о сеансе. Графики показывают скорость и задержку за последние пять минут.
- Индикатор под профилем показывает, обнаружены ли белые списки в мобильной сети. Карточка содержит оператора, длительность ограничений и уровень сигнала.
- После звонка и при смене мобильной сети приложение проверяет связь и при необходимости восстанавливает туннель. Для обычной проверки после звонка разрешение «Телефон» необязательно.
- «Автоподключение» восстанавливает работавший VPN после сна устройства. Это удобно на автомобильных магнитолах.
- В карточке профиля через «⋯» можно выбрать значок, цвет и подпись. В настройках есть поиск и список разрешений с пояснениями.
- В «Обратной связи» доступны история отчётов и ответы разработчика.
- Упрощённый режим отключает эффект стекла и анимацию переключения вкладок.
- В журнале можно просмотреть все события или только ошибки с пояснениями.
- Раздел «Обход» позволяет выбрать приложения, которые работают вне VPN или только через него.
- Подключением можно управлять через виджет и плитку быстрых настроек Android.
- Приложение предупреждает об окончании подписки за три дня и сообщает о доступных обновлениях.

## Установка

1. Скачайте и установите APK из [последнего выпуска](https://github.com/2kristalls36-hue/qWDTT-Client/releases/latest). Для большинства телефонов подходит `arm64-v8a`. Если архитектура неизвестна, выберите `universal`.
2. На вкладке «Профили» добавьте профиль от владельца сервера по ссылке, QR-коду или из файла.
3. На главном экране нажмите «Подключиться» и разрешите Android создать VPN-соединение.

Проверка обновлений доступна в разделе «Настройки» → «Обновления».

## Сборка

Требуются JDK 17, Android SDK (platform 35, build-tools 35.0.0, NDK 27.2.12479018) и Go 1.26.

```bash
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/27.2.12479018
./gradlew :app:testDebugUnitTest :app:assembleDebug -PtargetAbis=arm64-v8a
```

Клиентская библиотека на Go (`go_client/`) собирается автоматически. Без ключа подписи release-сборка подписывается отладочным ключом и не устанавливается поверх опубликованных версий.

## Выпуск версии

1. Увеличьте `versionName` в `app/build.gradle.kts` и отправьте изменения в `main`.
2. Запустите workflow: Actions → Release → Run workflow, отметьте «publish». Тег `v<versionName>` создаётся автоматически.

   Альтернатива: создать тег той же версии вручную:

   ```bash
   git tag v1.0.1
   git push origin v1.0.1
   ```

3. Workflow [Release](.github/workflows/release.yml) соберёт подписанные APK для `arm64-v8a`, `armeabi-v7a`, `x86_64` и `universal`, посчитает `SHA256SUMS.txt` и опубликует GitHub Release. Приложение предложит обновление при следующей проверке.

Теги с `-alpha`, `-beta` или `-rc` публикуются как пре-релизы, приложение их не предлагает.

Ключ подписи хранится в секретах репозитория: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.

## Лицензия

Проект распространяется по лицензии [GNU GPL v3](LICENSE).

## Происхождение проекта

qWDTT Client основан на исходном коде [qWDTT](https://github.com/SpaceNeuroX/proxy-turn-vk-android) (SpaceNeuroX), который, в свою очередь, развивает оригинальный проект [WDTT](https://github.com/amurcanov/proxy-turn-vk-android).

qWDTT Client не является официальной версией qWDTT или WDTT.

## Бренд

Логотип, цвета и шрифты: [docs/brand/BRANDBOOK.md](docs/brand/BRANDBOOK.md).
