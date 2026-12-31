# Пересборка vOS 1.0 на базе LineageOS 24.0

Скрипт компилирует приложения, системные оверлеи и код часов vOS, собирает SystemUI на основе двух готовых APK, встраивает их в готовые образы Android 17 и подписывает результат локальными ключами. Саму LineageOS из исходников он не компилирует. Сборка выполняется без root, подключения телефона, ADB и Fastboot. Автоматической установки нет.

Команды ниже выполняются в Bash из корня клонированного репозитория. При первом запуске подготовьте инструменты и исходные архивы. Если они уже на месте, переходите к [запуску](#запуск-в-подготовленной-папке).

Исходный код vOS распространяется под GPL-3.0-only. Отдельно загружаемые образы и инструменты имеют собственные лицензии.

## Подготовка после git clone на Linux x86-64

Для новой рабочей папки разумно выделить около 55 ГиБ с запасом на промежуточные образы. Фактический расход зависит от поддержки копирования при записи. Выберите путь без пробелов. Для проверок нужен `python` версии 3.11 или новее с включёнными `assert`. Достаточно стандартной библиотеки.

В локальной среде использованы Bash 5.3.20, GNU coreutils 9.12, diffutils 3.12, GNU findutils 4.11.0, Python 3.14.10, OpenJDK 27.0.1.1, OpenSSL 4.1.1, `avbtool` 1.4.0, e2fsprogs 1.47.4, `bsdtar` 3.8.11, Brotli 1.2.1 и UnZip 6.00. Они должны быть доступны через `PATH`. Из e2fsprogs используются `debugfs`, `e2fsck` и `resize2fs`.

Проверьте доступность команд и создайте каталоги. В Arch Linux программа `avbtool` входит в пакет `android-tools`. Для загрузки файлов из примера нужен `curl`.

```bash
(
  set -e
  test -f tools/rebuild.sh
  test -s art/bootanimation.zip
  for tool in bash python java javac openssl avbtool bsdtar brotli unzip curl \
    debugfs e2fsck resize2fs sha256sum cmp cp find
  do
    if ! command -v "$tool" >/dev/null
    then
      echo "Не найдена команда $tool" >&2
      exit 1
    fi
  done
  python -c 'from hashlib import file_digest'
  mkdir -p .build base/{maltose,gsi24,begonia}
)
```

### Инструменты

Этот блок загружает Android SDK Build-Tools 35.0.0, Android SDK Platform 35 ревизии 2 и avbroot 3.41.1. Он проверяет SHA-256 архивов до распаковки. Запустите его один раз в новой копии проекта.

```bash
(
  set -euo pipefail
  cd .build
  sdk=https://dl.google.com/android/repository
  curl -fL --retry 3 "$sdk/build-tools_r35_linux.zip" -o build-tools.zip
  curl -fL --retry 3 "$sdk/platform-35_r02.zip" -o platform.zip
  curl -fL --retry 3 -o avbroot.zip \
    https://github.com/chenxiaolong/avbroot/releases/download/v3.41.1/avbroot-3.41.1-x86_64-unknown-linux-gnu.zip
  sha256sum --check <<'HASHES'
bd3a4966912eb8b30ed0d00b0cda6b6543b949d5ffe00bea54c04c81e1561d88  build-tools.zip
0988cacad01b38a18a47bac14a0695f246bc76c1b06c0eeb8eb0dc825ab0c8e0  platform.zip
caff9f4e0cf35a10d5df4672b2f62b406b4328846a32ea8126bf57a71e440bc4  avbroot.zip
HASHES
  unzip -qo build-tools.zip
  unzip -qo platform.zip
  unzip -qo avbroot.zip
  chmod +x avbroot android-15/{aapt2,d8,dexdump,zipalign,apksigner}
  test -s android-35/android.jar
  ./avbroot --version
)
```

Сохраните имена каталогов из ZIP. Скрипты ожидают Build-Tools в `.build/android-15/`, а платформу SDK в `.build/android-35/`.

Studio и Home собираются с публичным SDK. Studio использует системную настройку `lock_screen_custom_clock_face` для записи параметров штатных часов. Для этого в образе есть [разрешение WRITE_SECURE_SETTINGS](src/privapp-permissions-vOS.xml). Сервис живых обоев и разрешение выбора компонента обоев не требуются.

### Исходные архивы

Если папка уже подготовлена, повторно загружать файлы не нужно. Для новой копии проекта сохраните каждый архив под указанным именем. Путь указан относительно корня проекта.

| Источник | Путь | SHA-256 |
|---|---|---|
| [LineageOS 24.0 для rosemary, 30.12.2026](https://mirrorbits.lineageos.org/full/rosemary/20261230/lineage-24.0-20261230-nightly-rosemary-signed.zip) | `base/maltose/lineage-24.0-20261230-nightly-rosemary-signed.zip` | `52107a531445ebd06045eab4e10e4edb04b1b79bffc1506e7f484ba42e796040` |
| [GSI 24.0 от 3Rr0rExE404, 15.12.2026](https://github.com/3Rr0rExE404/LineageOS_gsi/releases/download/24.0-2026.12.15/system-bvN4-2026.12.15.7z) | `base/gsi24/system-bvN4-2026.12.15.7z` | `ed2175f19f8168bc78a0e3887b66c8f5a419e2abca35f6fbca546b684417877a` |
| [Неофициальная LineageOS 23.2 для begonia, 28.03.2026](https://sourceforge.net/projects/danascape/files/begonia/lineage-23.2/20260328/lineage-23.2-20260328-UNOFFICIAL-begonia.zip/download) | `base/begonia/lineage-23.2-20260328-UNOFFICIAL-begonia.zip` | `15c33abc317f543391469d636feb42ed6539761a1b651e6a4390fd784e7193ca` |

Для `maltose` исходную подпись проверили [утилитой LineageOS](https://github.com/LineageOS/update_verifier). Для GSI хеш соответствует метаданным релиза GitHub. Для `begonia` SHA-256 вычислен локально после сверки с SHA-1 и MD5 на SourceForge. Другая дата выпуска требует повторной проверки разметки и совместимости.

Эти же три файла можно загрузить из терминала. Для подготовки потребуется около 3,3 ГиБ трафика. Если зеркало удалило выпуск, используйте сохранённую копию с тем же SHA-256. Проверка при запуске сборки отклонит другую версию и HTML-страницу вместо ZIP.

```bash
(
  set -euo pipefail
  m=lineage-24.0-20261230-nightly-rosemary-signed.zip
  g=system-bvN4-2026.12.15.7z
  b=lineage-23.2-20260328-UNOFFICIAL-begonia.zip
  curl -fL --retry 3 -o "base/maltose/$m" \
    "https://mirrorbits.lineageos.org/full/rosemary/20261230/$m"
  curl -fL --retry 3 -o "base/gsi24/$g" \
    "https://github.com/3Rr0rExE404/LineageOS_gsi/releases/download/24.0-2026.12.15/$g"
  curl -fL --retry 3 -o "base/begonia/$b" \
    "https://sourceforge.net/projects/danascape/files/begonia/lineage-23.2/20260328/$b/download"
)
```

## Шрифт часов

В `src/Common/assets` есть два шрифта. Контуры `VosClock.ttf` нужны рабочему столу. Для блокировки `art/system_clock_font.py` добавляет к ним таблицы COLRv1 и CPAL. Готовый `VosSystemClock.ttf` попадает в раздел product под именем `/product/fonts/VosClock.ttf`. Скрипт `tools/image.py` связывает его только с семейством `google-sans-flex-clock` в `/product/etc/fonts_customization.xml`. Значения оси ROND 0 и 100 дают сплошную заливку, диапазоны 1–8 и 99–92 меняют прозрачность и яркость граней. Оба APK содержат те же два файла. Для воспроизведения сборки достаточно уже включённых TTF.

Для изменения контуров отредактируйте `art/clock_font.py`. Готовый шрифт не требует установки Python-пакетов при сборке ROM. Для повторной генерации и теста в отдельном окружении с системной FreeType выполните

```bash
python3 -m venv .build/clock-env
.build/clock-env/bin/python -m pip install fonttools==4.69.1 freetype-py==2.5.1
.build/clock-env/bin/python art/clock_font.py
.build/clock-env/bin/python art/system_clock_font.py
.build/clock-env/bin/python art/test_clock_font.py
.build/clock-env/bin/python art/test_system_clock_font.py
python3 -m unittest tools.test_clock_fonts
```

Тест пересобирает файл во временной папке и сравнивает байты. FreeType проверяет четыре оси, границы знаков и ширину строки, в том числе при малой толщине для Always-On Display. Воспроизведение на реальной панели AOD требует отдельной проверки.

## Пересборка графики по желанию

Готовые обои и архив загрузки включены в репозиторий. Для изменения обоев понадобятся g++ и Pillow. Чтобы пересобрать только новые обои, используйте `python3 art/make.py 8 9 10 11`. Для заставки нужны Python, Pillow и NumPy. Ключ `--preview` дополнительно требует FFmpeg с libx264 и создаёт видео `previews/Boot.mp4`.

```bash
python3 art/make.py
python3 art/boot.py --preview
```

Команда `python3 art/boot.py` без ключа заново создаёт только `art/bootanimation.zip`. Генератор проверяет целостность архива и совпадение кадров в точке повтора. При следующей сборке архив попадёт в `product/media`, включая тёмную версию, если она была в базе.

## Запуск в подготовленной папке

Сохраните нужные прежние сборки отдельно. Скрипт перезаписывает одноимённые файлы в `work/`, `out/` и `reports/`. Все три исходных архива должны находиться на месте. Скрипт сам создаёт `work/`, `out/`, `reports/` и `.keys/`. Загрузка файлов в него не входит.

```bash
unset PYTHONOPTIMIZE VOS_BUILD_TOOLS VOS_PLATFORM
bash tools/rebuild.sh
```

Сначала скрипт сверяет SHA-256 исходных архивов. После сборки он проверяет образы, подписи, ресурсы и содержимое ZIP. Проверка `tools/check_ui.py` сравнивает обои и файлы тем внутри Studio с исходниками, проверяет целостность архива загрузки, порядок и размеры кадров. Результаты находятся в `reports/ui-assets.txt` и `reports/themes.txt`. Если команда завершилась с ошибкой, файлы в `out/` могут относиться к разным запускам. Итоги проверок находятся в `reports/checks.txt`, журналы и перечни изменений по каждой цели — в `reports/*.log` и `reports/*.json`. Повторно проверить контрольные суммы готовых файлов можно из корня проекта.

```bash
(cd out && sha256sum --check SHA256SUMS)
```

### Как собирается SystemUI

1. [compile.sh](tools/clock/compile.sh) получает Android 36 Test SDK из AOSP, dexlib2 и зависимости, проверяет SHA-256 и запускает javac и D8. Для скрытых API обоев здесь нужен именно Test SDK. Список модулей и контрольные суммы записаны в скрипте.
2. [vos_clock.py](tools/vos_clock.py) проверяет хеш и платформенную подпись входного SystemUI. [ClockLink](tools/clock/ClockLink.java) сохраняет оптимизированный код конкретной базы и связывает новые методы отрисовки, измерения и AOD с исходными реализациями FlexClockViewGroup. Сборка останавливается при другом APK или несовпадении сигнатур. Для новых баз требуется отдельная проверка совместимости.
3. Маркер `assets/vos/keyguard-clock-api` в SystemUI сообщает Studio о наличии расширения. Скомпилированные пакеты сохраняются в `work/sysui/{maltose,gsi}/SystemUI.apk`. У begonia тот же SystemUI, что у GSI. Отдельная установка APK на телефон не поддерживается.
4. [vos_platform.py](tools/vos_platform.py) сверяет подписи приложений и выпускает связанный комплект с новым сертификатом платформы. Меняются 67 внешних APK в maltose и 66 в GSI, включая framework-res и SystemUI. Обновляются записи platform в SELinux и три модуля APEX с вложенными платформенными приложениями. Модули получают собственные ключи контейнера и полезной нагрузки, поставляются без сжатия и проверяются через apksigner и avbtool. Старый DEX-кеш SystemUI исключается из образов для повторной компиляции ART.
5. Для GSI обновляются метаданные fs-verity двух APK в system/framework и подписанный BuildManifest с отдельным файлом v4. Инвентарь сертификатов проверяется повторно перед упаковкой. Закрытые ключи остаются в каталоге сборки.

**Совместимость.** Считайте выпуск новой платформой для чистой установки на тестовое устройство. Существующие данные приложений, старые APEX и виртуальные машины могут быть привязаны к прежним сертификатам. В vendor порта begonia сервис Soter сохраняет исходную подпись, несовместимую с новым системным UID. Работа Soter и IFAA под вопросом. Первую загрузку и разблокировку на аппаратных целях необходимо проверить отдельно.

**Ключи подписи.** При первом запуске `tools/keys.sh` создаёт в `.keys/` ключи AVB, OTA и приложений. `tools/clock/keys.sh` создаёт в `.keys/vos/` отдельные ключи платформы, BuildManifest и модулей APEX. Храните закрытую резервную копию для следующих выпусков. Не публикуйте эту папку и не отправляйте весь рабочий каталог. Скрипт копирует в `reports/` открытые ключи и сертификаты. Журналы сборки могут содержать абсолютные пути с именем пользователя. Проверьте их перед публикацией. Новые ключи изменят подписи. Из-за ключей и временных меток повторная сборка может дать другие SHA-256.

## Что получится в out/

- **maltose** — тестовый A/B OTA ZIP для Redmi Note 10S. В исходной сборке `rosemary` вариант `maltose` явно указан в списке устройств. Пакет сохраняет низкоуровневые разделы исходной OTA.
- **begonia** — экспериментальный блочный OTA ZIP для Redmi Note 8 Pro Global и EU. Системный раздел взят из GSI 24.0, а `boot`, `dtbo` и `vendor` — из [сборки 23.2 для устройства](https://squadri.me/devices/begonia-lineageos/). Версия India и `begoniain` исключены.
- **GSI arm64** — отдельный образ раздела `system` в формате ext4. Для загрузки ему нужны совместимые аппаратные разделы устройства.

Все три результата имеют пометку `TEST`. Локальные проверки не подтверждают загрузку на телефоне, работу модема, камеры или других аппаратных компонентов. Подпись vOS отличается от подписи LineageOS.

Файлы `Android.bp` и `lineage/vos.mk` предназначены для отдельной интеграции в дерево LineageOS через `vendor/vos`. Скрипт `tools/rebuild.sh` их не использует. Сборка этих модулей через Soong не проверялась.

При отдельной интеграции через Soong скопируйте шрифт в `$(TARGET_COPY_OUT_PRODUCT)/fonts/VosClock.ttf` и укажите это имя в существующем семействе `google-sans-flex-clock` конфигурации продукта. Скрипт `tools/image.py` выполняет эти операции только для трёх переупаковываемых образов.


## Расширенные часы в исходниках LineageOS

Этот вариант предназначен для полной сборки `lineage-24.0` с собственным SystemUI. В `tools/rebuild.sh` используются уже собранные базы. Изменить их Java-код через [оверлей ресурсов](https://source.android.com/docs/core/runtime/rros) нельзя. Включение только `vos.mk` или установка Studio отдельно не добавляют шейдер в SystemUI.

1. В синхронизированном дереве Android поместите репозиторий в `vendor/vos`. В конфигурации продукта после LineageOS добавьте `$(call inherit-product, vendor/vos/lineage/vos.mk)`.
2. В корне Android проверьте и примените патч. Если проверка не проходит, сопоставьте изменения с текущей версией контроллеров часов.

```bash
git -C frameworks/base apply --check "$PWD/vendor/vos/lineage/systemui-clock.patch"
git -C frameworks/base apply "$PWD/vendor/vos/lineage/systemui-clock.patch"
```

3. В обычной среде сборки выполните `source build/envsetup.sh`, выберите продукт через `lunch`, соберите `m SystemUI vOSStudio vOSHome vOSShell vOSFramework` и затем полный образ целевого устройства. Подпись и разрешения SystemUI должны определяться этой же сборкой платформы.
4. Чтобы использовать цветной шрифт и для компактных часов, добавьте `src/Common/assets/VosSystemClock.ttf` в системное семейство `google-sans-flex-clock` вашего продукта. Штатный механизм шрифтов зависит от устройства. Вариант на готовых базах выполняет это через `tools/image.py`.
5. На тестовой системе откройте «Темы vOS» → «Блокировка» → «Часы vOS». Проверьте изменение размера и координат, смену пользователя, поворот, уведомления, переход в AOD и возврат. Проверьте оба формата времени и смену часового пояса.

Патч добавляет в SystemUI метаданные `org.vos.systemui.CLOCK_API=1` и подключает [VosKeyguardClock](src/SystemUI/java/org/vos/systemui/VosKeyguardClock.java) к большому циферблату. Он использует текущее статичное изображение, которое SystemUI читает в фоновом потоке. Дополнительного окна или службы обоев нет. Если системный контейнер ограничивает размещение, часы вписываются в его границы. В компактном режиме, на AOD, при отсутствии доступного фона для рефракции или при ошибке остаётся штатная отрисовка.

Для отдельной проверки через Soong в подготовленном дереве с патчем запустите `bash vendor/vos/tools/build-systemui.sh rosemary` или `bash vendor/vos/tools/build-systemui.sh gsi`. Скрипт проверяет маркер в манифесте и подпись платформы. Подготовленный продукт GSI также используется для begonia.

Проверено применение патча к исходникам LineageOS 24. Полную сборку платформы через Soong локально не запускали. В трёх тестовых образах используются инкрементальные сборки SystemUI, описанные выше. Оба APK прошли проверку ART на эмуляторе Android 17 x86_64. В отдельном тестовом приложении проверены рендерер и жесты из собранного DEX, включая удержание, перетаскивание, смену пальцев при масштабировании, отмену и подтверждение в памяти. Это не подтверждает запуск самого Keyguard на ARM64.

### Проверка жестов на устройстве

`tools/check.sh` запускает тесты геометрии и проверяет, что в SystemUI обеих баз присутствуют вызовы обработчиков касаний и возврат к штатным методам ViewGroup. Для проверки взаимодействия с Android на каждой из трёх целей нужен отдельный запуск.

- Включите большие часы vOS и `vos_keyguard_hold_edit` через интерфейс «Темы vOS». Проверьте свайп до долгого нажатия и обычное взаимодействие вне часов. Отключите удержание и убедитесь, что редактор не открывается.
- После удержания перетащите часы тем же пальцем. Проверьте все четыре грани рамки, изменение масштаба двумя пальцами, продолжение движения оставшимся пальцем, центровку и отмену. В том числе проверьте непрерывное движение дольше штатного времени отключения экрана.
- Подтвердите правку на защищённом устройстве. До обычной разблокировки положение в `Settings.Secure.vos_lock_design` должно оставаться прежним. После разблокировки в пределах 30 секунд при включённом экране проверьте изменённые размеры и координаты, остальные параметры темы и повторную блокировку.
- Проверьте сброс при выключении экрана, начале нового редактирования, смене пользователя или темы до подтверждения. Без подтверждения редактор должен исчезнуть через 18 секунд бездействия или при уходе большого циферблата с экрана.

### Встроенный DSU Sideloader

Интерфейс [DsuActivity](src/Studio/java/org/vos/studio/DsuActivity.java) собирается в vOSStudio. Отдельный значок открывает его из списка приложений. При сборке из исходников `lineage/vos.mk` включает DynamicSystemInstallationService. В используемых готовых базах этот пакет уже присутствует. Для установки нужны привилегированное размещение Studio и [разрешение INSTALL_DYNAMIC_SYSTEM в product](src/privapp-permissions-vOS.xml). Службе Android остаются управление гостевой системой и перезагрузка.

- [DsuImage](src/Studio/java/org/vos/studio/DsuImage.java) определяет контейнер по содержимому, проверяет размеры ext4, EROFS или F2FS и передаёт распакованные данные в gzip. Максимальный размер 32 ГиБ ограничивается также доступным местом. SHA-256 вычисляется по распакованным данным с учётом хвоста AVB.
- [DsuStatus](src/Studio/java/org/vos/studio/DsuStatus.java) проверяет профиль, разрешения, подпись и UID системного пакета, читает признаки динамической разметки и подписывается на состояние службы через Messenger. Протокол сверялся с [DynamicSystemClient в LineageOS 24](https://github.com/LineageOS/android_frameworks_base/blob/lineage-24.0/core/java/android/os/image/DynamicSystemClient.java). Перед запросом установки повторно проверяется отсутствие активной DSU.
- После подтверждения [DsuProvider](src/Studio/java/org/vos/studio/DsuProvider.java) даёт пакету `com.android.dynsystem` временный доступ к одному URI с окончанием `.gz`. Установщик получает точный распакованный размер. Открытие разрешено на чтение системному UID в течение 15 минут. После выдачи дескриптора копия удаляется из кэша. При отмене копию можно убрать вручную. Исходный файл остаётся у пользователя.
- Входящие ссылки не служат командой установки. Используются системный выбор файлов и [VerificationActivity](https://github.com/LineageOS/android_frameworks_base/blob/lineage-24.0/packages/DynamicSystemInstallationService/src/com/android/dynsystem/VerificationActivity.java). Приложение не запрашивает MANAGE_DYNAMIC_SYSTEM, root, доступ ко всем файлам или разрешение на перезагрузку.

Для проверки обработчика на полном собранном образе выполните из корня проекта следующие команды.

```bash
mkdir -p work/dsu-test
javac -encoding UTF-8 -d work/dsu-test src/Studio/java/org/vos/studio/DsuImage.java src/Studio/tests/DsuImageTest.java
gsi=$(echo out/vOS-*-GSI-*.img)
java -Xmx64m -cp work/dsu-test org.vos.studio.DsuImageTest "$gsi" "$(sha256sum "$gsi" | cut -d' ' -f1)"
```

В эмуляторе отдельно проверьте отклонение OTA, выбор локального GZIP, недостаток места, сравнение сумм и удаление копии. На совместимом тестовом телефоне необходимо проверить получение статуса, отмену при вводе PIN, передачу подтверждённого файла, системное уведомление, однократную загрузку и возврат. Используйте доверенный совместимый образ и резервную копию данных.
