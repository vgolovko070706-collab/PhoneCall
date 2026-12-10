# Сторонние компоненты / Third-party notices

Внутри `phonecall-*.jar` (папка `META-INF/jars`) лежат:

| Компонент | Лицензия | Где взять |
|---|---|---|
| **JCEF** (Java Chromium Embedded Framework), `jcef-api` | BSD 3-Clause, © The Chromium Embedded Framework Authors; текст лицензии — `LICENSE.txt` внутри jar | https://github.com/chromiumembedded/java-cef |
| **jcefmaven** | Apache License 2.0, © FriwiDev | https://github.com/jcefmaven/jcefmaven, текст лицензии: https://www.apache.org/licenses/LICENSE-2.0 |

Сам Chromium/CEF (`jcef-natives-*`) **не входит** в мод: он скачивается с Maven Central при первом открытии браузера
после согласия игрока. Его лицензии (BSD и сторонние компоненты Chromium) лежат в скачанной папке.

Inside `phonecall-*.jar` (`META-INF/jars`): JCEF `jcef-api` (BSD 3-Clause, license text included in the jar)
and jcefmaven (Apache License 2.0). Chromium/CEF binaries are not bundled; they are downloaded from Maven Central
on first use after the player agrees.
