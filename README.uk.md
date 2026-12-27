<p align="center">
  <img src="docs/readme/hero.webp" width="100%" alt="Nocturne: один музичний плеєр для YouTube Music, Spotify, SoundCloud, Apple Music і Deezer">
</p>

<p align="center"><a href="README.md">English</a> · <b>Українська</b></p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest"><img src="https://img.shields.io/github/v/release/Lenny-Akumu/Nocturne?style=for-the-badge&label=Version&color=8B6BFF&labelColor=3B2A80&logo=github" alt="Version"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases"><img src="https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/badges/downloads.svg" alt="Downloads"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/stargazers"><img src="https://img.shields.io/github/stars/Lenny-Akumu/Nocturne?style=for-the-badge&label=Stars&color=FFB547&labelColor=7A4A00&logo=github" alt="Stars"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPL--3.0-4FC3F7?style=for-the-badge&labelColor=0B4A66" alt="GPL-3.0"></a>
</p>

<p align="center">
  Музичний плеєр, який грає з <b>YouTube Music</b>, <b>Spotify</b>, <b>SoundCloud</b>, <b>Apple Music</b> і <b>Deezer</b> в одному місці.<br>
  Без реклами, з відкритим кодом, одна кодова база на Kotlin Multiplatform.
</p>

<p align="center">
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=nocturne"><img src="docs/orion-store-badge.png" height="56" alt="Get on Orion Store"></a>
</p>

<p align="center"><img src="docs/readme/divider.svg" width="640" alt=""></p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-android.apk"><img src="docs/readme/dl/android-uk.svg" height="72" alt="Android"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-ios.ipa"><img src="docs/readme/dl/iphone-uk.svg" height="72" alt="iPhone"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-Setup.exe"><img src="docs/readme/dl/windows-uk.svg" height="72" alt="Windows"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-macos-arm64.dmg"><img src="docs/readme/dl/macos-uk.svg" height="72" alt="macOS"></a>
</p>

<p align="center">
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.deb"><img src="docs/readme/dl/deb-uk.svg" height="72" alt="Linux Mint, Ubuntu, Debian"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.rpm"><img src="docs/readme/dl/rpm-uk.svg" height="72" alt="Fedora, openSUSE"></a>
  <a href="https://github.com/Lenny-Akumu/Nocturne/releases/latest/download/Nocturne-linux-x64.tar.gz"><img src="docs/readme/dl/targz-uk.svg" height="72" alt="Arch, CachyOS and other Linux"></a>
</p>

<p align="center"><img src="docs/readme/divider.svg" width="640" alt=""></p>

<p align="center">
  <a href="https://t.me/nocturne_mus"><img src="docs/readme/dl/telegram-uk.svg" height="72" alt="Telegram: приєднуйся до каналу"></a>
</p>

<details>
<summary><b>Звідки грає музика</b></summary>
<br>

У кожного треку, альбому чи плейлиста є значок, звідки його взято.

| | Джерело | Що доступно | Звідки йде звук |
|---|---|---|---|
| 🔴 | **YouTube Music** | головна стрічка, пошук (треки, альбоми, плейлисти, артисти), радіо, підказки пошуку | YouTube |
| 🟢 | **Spotify** | пошук, альбоми, плейлисти, артисти, нові релізи | оригінальний запис у додатку Spotify (Premium), інакше той самий запис з YouTube Music |
| 🟠 | **SoundCloud** | пошук, треки, сети, артисти, чарти | SoundCloud, а якщо в треку немає потоку, то YouTube Music |
| 🩷 | **Apple Music** | пошук, пісні, альбоми, артисти, без входу | той самий запис з YouTube Music |
| 🟣 | **Deezer** | пошук, пісні, альбоми, плейлисти, артисти, без входу | той самий запис з YouTube Music |
| 📁 | **На пристрої** | твої аудіофайли | сам файл |

Посилання `music.youtube.com`, `youtube.com`, `open.spotify.com`, `soundcloud.com`, `music.apple.com` і `deezer.com` можна вставити прямо в пошук, а на Android відкрити або «поділитися» ними в Nocturne.

Якщо пісня не грає, Nocturne пробує свіже посилання, інший формат, а потім ту саму пісню з іншого сервісу. Джерело пісні можна перемкнути й вручну прямо в плеєрі.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-screens.svg" height="30" align="top"> Скріни

<table>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/1.jpg" width="100%" alt="Головна"><br><sub>Головна</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/2.jpg" width="100%" alt="Плеєр"><br><sub>Плеєр</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/3.jpg" width="100%" alt="Текст пісні"><br><sub>Текст пісні</sub></td>
  </tr>
  <tr>
    <td width="33%" align="center"><img src="docs/screenshots/4.jpg" width="100%" alt="Черга"><br><sub>Далі в черзі</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/5.jpg" width="100%" alt="Пошук"><br><sub>Пошук по всіх сервісах</sub></td>
    <td width="33%" align="center"><img src="docs/screenshots/6.jpg" width="100%" alt="Налаштування"><br><sub>Налаштування</sub></td>
  </tr>
</table>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-features.svg" height="30" align="top"> Що вміє

<table>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-services.svg" height="48" alt=""><br>
      <strong>Три сервіси в одному</strong><br>
      Пошук, бібліотеки й рекомендації з YouTube Music, Spotify, SoundCloud, Apple Music і Deezer. Вподобане й плейлисти синхронізуються з акаунтами, а сервіси для рекомендацій обираєш сам.<br><br>
      <code>YouTube Music</code> <code>Spotify</code> <code>SoundCloud</code> <code>Apple Music</code> <code>Deezer</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-lyrics.svg" height="48" alt=""><br>
      <strong>Тексти пісень</strong><br>
      Синхронізований текст, переклад кожного рядка, власна синхронізація, картки з текстом для сторіс і розпізнавання тексту з пісні.<br><br>
      <code>LRCLIB</code> <code>Переклад</code> <code>Віджет на ПК</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-sound.svg" height="48" alt=""><br>
      <strong>Звук</strong><br>
      Еквалайзер з пресетами, Bass Boost, Slowed + Reverb, Nightcore, DJ-переходи, кросфейд, без пауз між треками, рівна гучність і зміна швидкості без зміни тону.<br><br>
      <code>EQ</code> <code>Slowed + Reverb</code> <code>Nightcore</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-together.svg" height="48" alt=""><br>
      <strong>Слухати разом</strong><br>
      Друзі, чат і музична ДНК. Одна черга з друзями: летючі емодзі, пропозиції пісень з голосуванням, Blend і плейлисти, які редагуєте разом.<br><br>
      <code>Друзі</code> <code>Чат</code> <code>Blend</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-radio.svg" height="48" alt=""><br>
      <strong>Радіо й подкасти</strong><br>
      Тисячі живих радіостанцій з будь-якої країни, підписки на подкасти з продовженням з місця зупинки і живий текст ефіру.<br><br>
      <code>Радіо</code> <code>Подкасти</code> <code>Android Auto</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-library.svg" height="48" alt=""><br>
      <strong>Розумна бібліотека</strong><br>
      Розумні плейлисти з власними правилами, мікси під настрій, капсула часу, статистика слухання й досягнення.<br><br>
      <code>Мікси</code> <code>Статистика</code> <code>Досягнення</code>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <img src="docs/readme/f-designs.svg" height="48" alt=""><br>
      <strong>Сім дизайнів</strong><br>
      Material You 3, Liquid Glass зі справжнім заломленням лінзи, Windows Aurora, Pixel, Linux, Arch і Terminal на телефонах, планшетах і ПК. Свій дизайн під кожен пристрій, акцент за треком, сезонні ефекти й свій фон.<br><br>
      <code>Material You</code> <code>Liquid Glass</code> <code>Aurora</code>
    </td>
    <td width="50%" valign="top">
      <img src="docs/readme/f-desktop.svg" height="48" alt=""><br>
      <strong>На ПК</strong><br>
      Mica і Acrylic на Windows 11, трей, плаваючий міні-плеєр, глобальні гарячі клавіші, Discord Rich Presence і MPRIS на Linux.<br><br>
      <code>Windows</code> <code>macOS</code> <code>Linux</code>
    </td>
  </tr>
</table>

### І ще

- **Що це грає?** Nocturne розпізнає пісню, яка звучить навколо.
- **Пошук за текстом**: напиши рядок, який пам'ятаєш, і знайди пісню.
- **Коментарі** з YouTube і SoundCloud з клікабельними таймкодами.
- **Офлайн**: завантажуй пісні, плейлисти й альбоми з будь-якого сервісу, кільце показує, скільки вже збережено. Автозавантаження вподобаного через Wi-Fi.
- **Плейлисти під себе**: своє фото як обкладинка, папки, сортування, копіювання плейлиста в інший сервіс.
- **Акаунт Nocturne і синхронізація**: телефон, ПК і iPhone в одній бібліотеці, а оновлення доходить на всі твої пристрої.
- **Скроблінг у Last.fm**, віджети будь-якого розміру, віджети на екрані блокування iPhone.
- **13 мов інтерфейсу**: українська, англійська, польська, чеська, німецька, французька, іспанська, італійська, португальська, турецька, японська, корейська, китайська.

<details>
<summary><b>Гарячі клавіші на ПК</b></summary>
<br>

| Клавіші | Дія |
|---|---|
| `Ctrl` + `Space` | відтворення / пауза |
| `Ctrl` + `→` / `←` | наступний / попередній трек |
| `Ctrl` + `Shift` + `→` / `←` | перемотка вперед / назад |
| Медіаклавіші | працюють будь-де, поки щось грає |
| `Esc` | назад |

Усі клавіші можна перепризначити в **Налаштування → Гарячі клавіші**, а на Windows вони працюють і коли вікно згорнуте.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-install.svg" height="30" align="top"> Встановлення

Кнопки вгорі завжди ведуть на останню версію. Усі збірки також лежать у [**Releases**](https://github.com/Lenny-Akumu/Nocturne/releases).

| Платформа | Файл | Як поставити |
|---|---|---|
| **Android** 8.0+ | `Nocturne-android.apk` | Відкрий APK, або встанови через [**Orion Store**](https://rookieenough.github.io/Orion-Data/app/?id=nocturne), тоді оновлення приходитимуть самі |
| **Windows** 10 / 11 | `Nocturne-Setup.exe` | Запусти інсталятор. Аудіодвижок (libVLC) уже вбудований, оновлення ставляться з самого застосунку |
| **macOS** (Apple Silicon) | `Nocturne-macos-arm64.dmg` | Відкрий dmg і перетягни Nocturne в «Програми» |
| **Linux** Mint, Ubuntu, Debian, Pop!_OS, Zorin | `Nocturne-linux-x64.deb` | Відкрий його, установник пакетів сам додасть VLC |
| **Linux** Fedora, openSUSE, Nobara | `Nocturne-linux-x64.rpm` | Відкрий його, або `sudo dnf install ./Nocturne-linux-x64.rpm` |
| **Linux** Arch, CachyOS, Manjaro, будь-який інший | `Nocturne-linux-x64.tar.gz` | Однією командою нижче (оновлення ставляться з застосунку), або `makepkg -si` з [`packaging/linux/PKGBUILD`](packaging/linux/PKGBUILD) |
| **iPhone** | `Nocturne-ios.ipa` | Через TrollStore, SideStore або AltStore. Оновлення ставляться з застосунку |

> **Windows:** якщо SmartScreen пише «Windows захистила ваш ПК», натисни **Докладніше** → **Виконати все одно**. Інсталятор поки не підписаний, тому Windows його не знає. Код відкритий, а збірка йде тут, на GitHub Actions.

> **macOS:** Nocturne не підписаний Apple. Якщо macOS пише, що застосунок пошкоджений або не відкривається, виконай один раз у Терміналі:
>
> ```sh
> xattr -cr /Applications/Nocturne.app
> ```

**Linux** однією командою, на будь-якому дистрибутиві: завантажить останню версію, за потреби поставить VLC, додасть Nocturne у меню застосунків і команду `nocturne`. Працює на GNOME, KDE, Cinnamon і тайлових niri, Hyprland, Sway.

```sh
curl -fsSL https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/main/install.sh | sh
```

Видалити: `curl -fsSL https://raw.githubusercontent.com/Lenny-Akumu/Nocturne/main/install.sh | sh -s -- --uninstall`

<details>
<summary><b>Вхід в акаунти</b></summary>
<br>

**Налаштування → Акаунти**: вхід, щоб підтягнути вподобані треки, плейлисти, альбоми й артистів.

- **YouTube Music**: «Sign in with Google» на Android або вхід через QR-код з телефона на ПК.
- **SoundCloud**: вхід у вбудованому браузері.
- **Spotify**: створи застосунок на [developer.spotify.com/dashboard](https://developer.spotify.com/dashboard), додай Redirect URI `nocturne://spotify-callback` (Android, iOS) і `http://127.0.0.1:43821/callback` (ПК), у «User Management» додай email свого акаунта Spotify, встав **Client ID** у Налаштування → Акаунти → Spotify і натисни «Continue with Spotify». Вхід через PKCE, Client Secret не потрібен.

</details>

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-build.svg" height="30" align="top"> Збірка з вихідного коду

Потрібні **JDK 21+**, а для Android ще **Android SDK** (compileSdk 37).

```bash
# Android APK
./gradlew :composeApp:assembleRelease

# Запустити десктоп-версію
./gradlew :composeApp:run

# Образ застосунку для поточної ОС (Windows, macOS або Linux)
./gradlew :composeApp:createReleaseDistributable
```

Щоб підписати APK власним ключем, задай змінні середовища `NOCTURNE_KEYSTORE`, `NOCTURNE_KEYSTORE_PASSWORD`, `NOCTURNE_KEY_ALIAS` і `NOCTURNE_KEY_PASSWORD`. Без них використовується debug-ключ.

Для CI додай у **Settings → Secrets and variables → Actions** секрети `NOCTURNE_KEYSTORE_BASE64` (вміст `.jks` у base64), `NOCTURNE_KEYSTORE_PASSWORD`, `NOCTURNE_KEY_ALIAS` і `NOCTURNE_KEY_PASSWORD`. Без них кожна збірка підписується новим тимчасовим ключем, і нова версія не встановиться поверх старої.

Версія задається в `composeApp/src/commonMain/kotlin/app/nocturne/BuildInfo.kt`. Реліз: **Actions → Build → Run workflow** з галочкою *release*, або пуш тегу `v<версія>`. Опис релізу береться з «Що нового» в `Changelog.kt`.

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-structure.svg" height="30" align="top"> Як влаштований проєкт

<table>
  <tr><td><strong>Частина</strong></td><td><strong>Що робить</strong></td></tr>
  <tr><td><code>composeApp/src/commonMain</code></td><td>Спільний UI (Compose Multiplatform, Material 3), моделі, черга плеєра, InnerTube (YouTube Music), Spotify Web API, LRCLIB, бібліотека</td></tr>
  <tr><td><code>composeApp/src/jvmShared</code></td><td>Код для Android і ПК: NewPipe Extractor (потоки YouTube і SoundCloud), файлове сховище</td></tr>
  <tr><td><code>composeApp/src/androidMain</code></td><td>Media3 ExoPlayer, MediaSessionService, Android Auto, віджети, Material You</td></tr>
  <tr><td><code>composeApp/src/desktopMain</code></td><td>Вбудований libVLC (vlcj), Mica і Acrylic через DWM, трей, MPRIS, оновлення лише змінених файлів</td></tr>
  <tr><td><code>composeApp/src/iosMain</code> · <code>iosApp</code></td><td>Плеєр і віджети для iPhone</td></tr>
  <tr><td><code>.github/workflows/build.yml</code></td><td>Збірки для всіх платформ і релізи: кожна платформа додається в реліз, щойно зібралась</td></tr>
</table>

| Шар | Технології |
|---|---|
| UI | Compose Multiplatform, Material 3, MaterialKolor, Coil 3, Backdrop (Liquid Glass), Haze |
| Мережа | Ktor, OkHttp, kotlinx.serialization |
| Потоки | NewPipe Extractor |
| Відтворення | Media3 ExoPlayer (Android), libVLC через vlcj (ПК), AVFoundation (iPhone) |

<p align="center"><img src="docs/readme/divider.svg" width="100%" alt=""></p>

## <img src="docs/readme/s-thanks.svg" height="30" align="top"> Подяки

- **[Metrolist](https://github.com/mostafaalagamy/Metrolist)**: натхнення для плеєра.
- **[NewPipe Extractor](https://github.com/TeamNewPipe/NewPipeExtractor)** (GPL-3.0): потоки YouTube і SoundCloud.
- **[LRCLIB](https://lrclib.net)**: синхронізовані тексти пісень.
- **[MaterialKolor](https://github.com/jordond/MaterialKolor)** (MIT): кольори Material You з обкладинок.
- **[Backdrop](https://github.com/Kyant0/AndroidLiquidGlass)** від Kyant (Apache-2.0): заломлення лінзи в Liquid Glass.
- **[Haze](https://github.com/chrisbanes/haze)** (Apache-2.0): розмиття фону.
- **[Monocraft](https://github.com/IdreesInc/Monocraft)** (SIL OFL 1.1): піксельний шрифт.

## <img src="docs/readme/s-disclaimer.svg" height="30" align="top"> Дисклеймер

Nocturne це неофіційний клієнт, не пов'язаний з YouTube, Google, Spotify, SoundCloud, Apple чи Deezer. Усі торгові марки належать їхнім власникам. Користуйся відповідно до умов сервісів і законів своєї країни.

## <img src="docs/readme/s-license.svg" height="30" align="top"> Ліцензія

Nocturne поширюється за ліцензією [GNU GPL v3.0](LICENSE): код відкритий, його можна вільно використовувати, змінювати й поширювати за умови, що похідні роботи теж лишаються під GPL-3.0.

<p align="center">Зроблено з 💜 для музики</p>
