<p align="center">
  <img src="docs/images/icon.png" width="128" alt="PhoneCall">
</p>

<h1 align="center">PhoneCall</h1>

<p align="center">
  <b>Телефон для Minecraft: звонки с голосом и видео, как в FaceTime</b><br>
  3D-телефон в руке, звонки друзьям в один клик, видео из игры, камера, галерея, заметки
</p>

<p align="center">
  <a href="https://github.com/vgolovko070706-collab/PhoneCall/releases/latest"><img src="https://img.shields.io/github/v/release/vgolovko070706-collab/PhoneCall?label=%D1%80%D0%B5%D0%BB%D0%B8%D0%B7&color=2ea44f" alt="Релиз"></a>
  <img src="https://img.shields.io/badge/Minecraft-26.3-62B47A" alt="Minecraft 26.3">
  <img src="https://img.shields.io/badge/Fabric-0.19.5+-DBD0B4" alt="Fabric">
  <img src="https://img.shields.io/badge/Paper-26.3-F96854" alt="Paper 26.3">
  <img src="https://img.shields.io/badge/Java-25-ED8B00" alt="Java 25">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue" alt="MIT"></a>
</p>

<p align="center">
  <a href="https://github.com/vgolovko070706-collab/PhoneCall/releases/latest"><b>⬇️ Скачать</b></a> ·
  <a href="#-установка">Установка</a> ·
  <a href="#-управление">Управление</a> ·
  <a href="#%EF%B8%8F-для-админов-сервера">Для админов</a> ·
  <a href="#-сборка-из-исходников">Сборка</a>
</p>

<p align="center">
  <img src="docs/images/call.png" alt="Видеозвонок: 3D-телефон в руке">
</p>

---

## ✨ Возможности

- 📱 **Телефон в руке.** Клавиша **K** достаёт 3D-телефон со скруглённым экраном и металлической рамкой, как у iPhone. По экрану можно нажимать мышкой прямо в мире.
- 📞 **Звонок в один клик.** Телефон сам создаёт голосовую группу [Plasmo Voice](https://modrinth.com/plugin/plasmo-voice) и зовёт в неё собеседника: команды `/groups` вводить не нужно.
- 👥 **Групповые звонки** до 16 человек, приглашение прямо во время звонка.
- 🎥 **Видео в звонке.** Собеседник видит **картинку игры, а не веб-камеру**. Основная камера показывает то, что видите вы. Фронтальная — «селфи»: персонаж держит телефон в вытянутой руке. Есть эффект камеры телефона, в кадре нет интерфейса (координат, чата, инвентаря).
- 🔔 **Входящие звонки** с мелодией: принять **Y**, отклонить **N**. Есть пропущенные и история звонков.
- 👤 **Контакты** со своими именами и список игроков онлайн с лицами.
- 📷 **Камера и галерея.** Снимки 560×1080 любой камерой, просмотр, удаление, «поставить обоями».
- 📝 **Заметки**, как в iPhone.
- 🖼️ **Свои обои** и 🎵 **свои рингтоны** (`.ogg`) из папок.
- ⚙️ **Настройки:** в какой руке телефон, как показывать звонок (в руке, окном или никак), крупность камеры, звуки.

## 🖼️ Скриншоты

| Как это видят другие игроки с модом | Главный экран и док |
|:---:|:---:|
| <img src="docs/images/outside.png" alt="Со стороны"> | <img src="docs/images/home.png" alt="Главный экран"> |

<p align="center"><b>Приложения: камера (селфи), галерея, заметки, настройки</b></p>
<p align="center"><img src="docs/images/apps.png" alt="Приложения"></p>

## 📦 Что нужно

| | Игрокам | Серверу |
|---|---|---|
| Игра | Minecraft **26.3** + [Fabric Loader](https://fabricmc.net/use/) 0.19.5+ | Paper **26.3** |
| Обязательно | [Fabric API](https://modrinth.com/mod/fabric-api), мод **PhoneCall** | — |
| Голос | Plasmo Voice (клиент) | Plasmo Voice + аддон pv-addon-groups |
| Видео и синхронизация звонков | — | плагин **PhoneCallVideo** |

Без плагина на сервере телефон тоже работает, но статусы звонка берутся из сообщений аддона в чате, а видео не передаётся.

## 🚀 Установка

**Игроку**
1. Скачайте `phonecall-0.9.0.jar` со страницы [релизов](https://github.com/vgolovko070706-collab/PhoneCall/releases/latest).
2. Положите его в `%APPDATA%\.minecraft\mods` вместе с Fabric API и Plasmo Voice.
3. Один раз в игре: клавиша **V** → вкладка **Activation** → включите активацию **Groups**.

**Серверу**
1. Положите `PhoneCallVideo-0.2.1.jar` в `plugins` (и Plasmo Voice + pv-addon-groups, если их нет).
2. Перезапустите сервер. Появится `plugins/PhoneCallVideo/config.yml` с комментариями на русском.

## 🎮 Управление

| Клавиша | Что делает |
|---|---|
| **K** | открыть или закрыть телефон |
| **Y** / **N** | принять или отклонить входящий звонок |
| **Esc** | внутри телефона — назад |
| Мышь | нажатия по экрану 3D-телефона |

Клавиши можно поменять в настройках управления Minecraft (раздел PhoneCall).

В звонке: 🟢 кнопка с камерой включает или выключает видео, 🔵 стрелки переключают фронтальную и основную камеру, 🔴 завершает звонок. Пока видео уходит собеседнику, на телефоне горит красная точка.

## 📁 Папки телефона

Все лежат в `%APPDATA%\.minecraft\phonecall` и создаются сами. В телефоне есть кнопка «Папка».

| Папка | Что в ней |
|---|---|
| `gallery` | фото с камеры; можно класть и свои PNG/JPG |
| `wallpapers` | свои обои — **ровно 560×1080**, PNG или JPG (Опции → «Свои обои») |
| `ringtones` | свои рингтоны — файлы **.ogg** (Опции → «Рингтон»). mp3 сначала переведите в ogg, например в Audacity |
| `notes` | заметки, обычные текстовые файлы |
| `deleted` | удалённые фото и заметки: они не стираются насовсем |

Контакты, история и настройки хранятся в `config/phonecall-*`.

## 🛠️ Для админов сервера

<p align="center"><img src="docs/images/how-it-works.png" alt="Как работает плагин"></p>

**Плагин делает только две вещи:**
1. **Синхронизирует звонки** (канал `phonecall:call`): кто кому звонит, кто ответил, отклонил, занят или вышел. Пакеты по 10–200 байт, только при событиях.
2. **Пересылает кадры видео** (канал `phonecall:video`) — только участникам того же звонка, которые его приняли. Кадр — готовый JPEG от клиента. Сервер его не декодирует, не обрабатывает и не сохраняет.

**Чего плагин не делает:** не меняет геймплей, не пишет на диск ничего, кроме `config.yml`, не читает чат и инвентари, не выполняет команды за игроков, не трогает голос (это Plasmo Voice). Игроков без мода он не трогает.

### Нагрузка

Процессор и память — почти ноль: пересылка кадра — это копирование массива байт, а на звонок в памяти хранится несколько КБ. Главное — **трафик**. Кадр 160×308 весит 4–12 КБ (измерено на настоящих кадрах), клиент шлёт до 12 кадров/с и пропускает одинаковые.

| Ситуация | Трафик сервера |
|---|---|
| Звонок без видео | практически 0 |
| 1 на 1, камера у одного | ~0,1 МБ/с на вход и на выход |
| 1 на 1, камеры у обоих | ~0,2 МБ/с в каждую сторону (≈1,8 Мбит/с) |
| 4 человека, все с камерой | до ~1,2 МБ/с на выход (срабатывает лимит) |

Потолок: число игроков с включённой камерой × `max-kbytes-per-second`.

### config.yml

```yaml
calls:
  enabled: true               # звонки через телефон
  ring-timeout-seconds: 45    # сколько звонит до «нет ответа» (10–300)
  max-members: 16             # человек в звонке (2–32)
video:
  enabled: true               # видео в звонках
  resolution: 160             # ширина кадра 32–240 (160 → 160×308)
  max-fps: 12                 # кадров/с от одного игрока (1–20)
  max-frame-bytes: 30000      # максимум байт на кадр (до 31000)
  max-kbytes-per-second: 300  # КБ/с на отправителя с учётом всех получателей (10–2000)
```

Экономный вариант: `resolution: 120`, `max-fps: 6`, `max-kbytes-per-second: 100` — трафика примерно в 3–4 раза меньше. `video.enabled: false` оставляет только звонки с голосом.

### Права и команды

| Право | По умолчанию | Что даёт |
|---|---|---|
| `phonecall.call` | все | звонить и принимать звонки |
| `phonecall.video` | все | включать видео |
| `phonecall.admin` | OP | `/phonecall status` и `/phonecall reload` |

- `/phonecall status` — лимиты, сколько игроков с модом, счётчики кадров и трафика, список звонков (кто в звонке и у кого камера).
- `/phonecall reload` — перечитать `config.yml` без перезапуска.

### Протокол

| Канал | Клиент → сервер | Сервер → клиент |
|---|---|---|
| `phonecall:call` | HELLO, START, INVITE, ACCEPT, DECLINE, HANGUP, CAM | WELCOME (лимиты), RING, STATE, ENDED, ERROR |
| `phonecall:video` | FRAME (JPEG до 30 000 байт), STOP | FRAME от участника, STOP |

## 🔒 Приватность

- Видео выключено по умолчанию и включается только кнопкой. Пока оно идёт, горит красная точка.
- Кадры получают только участники, принявшие звонок; это проверяет сервер, а не клиент.
- Передаётся только картинка мира Minecraft без интерфейса. Никаких веб-камер и микрофона: голос идёт через Plasmo Voice, как обычно.
- Сервер не хранит видео. Админ видит, кто с кем в звонке, но само видео не видит.

## 🧩 Как это устроено

- **Клиент:** Fabric, миксины без refmap (26.3 не обфусцирован).
- **3D-телефон** рисуется своей геометрией в руке от первого лица. Меню телефона рисуется интерфейсом игры в отдельную текстуру и накладывается на экран модели. Клики мыши переводятся обратным перспективным преобразованием.
- **Фронтальная камера** — второй проход отрисовки мира с камерой на конце вытянутой руки. Модель руки наводится точно на объектив.
- **Видео** снимается с видеокарты сразу после отрисовки мира (без HUD), проходит «объектив телефона» (резкость, виньетка, цвет), сжимается в JPEG и уходит плагину.
- **Свои рингтоны** декодирует встроенный в игру декодер Ogg Vorbis, звук идёт через Java Sound.

## 🏗️ Сборка из исходников

Нужен **JDK 25**.

```bash
cd mod     && ./gradlew build   # → mod/build/libs/phonecall-0.9.0.jar
cd plugin  && ./gradlew build   # → plugin/build/libs/PhoneCallVideo-0.2.1.jar
```

Все текстуры интерфейса рисует программа (картинок вручную нет):

```bash
java -Djava.awt.headless=true tools/TextureGen.java mod/src/main/resources/assets/phonecall/textures/gui
```

## ⚠️ Известные ограничения

- Пока только **Fabric 26.3**. Порт на 1.21.11 в планах.
- Фронтальная камера рисует мир второй раз (до 12 раз в секунду), на слабых ПК это заметно по FPS. С Sodium и Iris не проверялось.
- Индикатора «кто говорит» и кнопки выключения микрофона пока нет: нужен клиентский API Plasmo Voice.
- Если двое позвонят друг другу одновременно, оба звонка сбросятся с «занято».
- Рингтоны только `.ogg`, mp3 не поддерживается.
- Звонки вдвоём проверены на своём сервере Paper 26.3; всё остальное — самотестом в одиночной игре.

## 🗺️ Планы

- [ ] Встречный звонок соединяется в один
- [ ] Индикатор говорящего и выключение микрофона (Plasmo Voice API)
- [ ] Видеосетка 2×2 в групповом звонке
- [ ] Чат внутри звонка
- [ ] Порт на 1.21.11

## 👤 Автор

**Evnuh (egrytygh)**

Нашли ошибку или есть идея — откройте [issue](https://github.com/vgolovko070706-collab/PhoneCall/issues).

## 📄 Лицензия

[MIT](LICENSE) © 2026 Evnuh (egrytygh)

---

<details>
<summary><b>English</b></summary>

**PhoneCall** is a client-side Fabric mod for Minecraft 26.3 that adds a smartphone to the game:
a 3D phone in your hand, one-click voice calls on top of Plasmo Voice groups, group calls,
in-game video calls (the game view or a "selfie" camera, never a webcam), incoming call ringing,
call history, contacts, a camera with gallery, notes, custom wallpapers and `.ogg` ringtones.

**PhoneCallVideo** is a tiny Paper 26.3 plugin that keeps calls in sync and relays JPEG video
frames only between players who accepted the same call. It never decodes or stores frames and has
per-player limits for frame rate, frame size and bandwidth (see `config.yml`).

Install: put `phonecall-0.9.0.jar` with Fabric API and Plasmo Voice into `mods`; put
`PhoneCallVideo-0.2.1.jar` into the server's `plugins`. Build with JDK 25: `./gradlew build` in `mod/` and `plugin/`.

Author: **Evnuh (egrytygh)**. License: MIT.
</details>
