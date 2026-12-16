# AntennaPod-Fork „Kategorien“ – offene Arbeiten

Stand: 2026-12-16 · Branch `kategorien` (Fork von AntennaPod/AntennaPod, GPL-3.0)

Ziel: Podcasts überall nach Kategorien (= AntennaPod-Tags) gruppiert.

## Erledigt (alle emulator-getestet, gepusht)
1. Abos nach Kategorie gruppiert (einklappbare Abschnitte, Menü „Group by tag“)
2. Inbox: Kategorie-Chips mit Zähler, gruppiert mit einklappbaren Köpfen
3. „Neue Episoden einer Kategorie → Warteschlange“ (Inbox-Menü, Long-Press Chip/Abschnittskopf)
4. Drag & Drop zwischen Abo-Abschnitten (Liste + Raster)
- Tag-Dialog zeigt alle vorhandenen Tags als Chips; Podcast-Seite zeigt Tags
- Episoden in der Warteschlange bleiben in der Inbox, Queue-Badge auf Abos
- Einstellung Bildgröße in Listen (normal/klein/keins)
- Abo-Listenansicht zeigt Tags unter dem Namen

## Offen
- Nächste Wünsche des Nutzers abwarten (z. B. Merge in eigenen Hauptbranch, Release-Build)
- Bei Weitergabe: App/Logo umbenennen (Markenrecht AntennaPod), Quellcode öffentlich halten
- **Keine PRs an upstream** (AGENTS.md verlangt triagiertes Issue)

## Build
`local.properties` (sdk.dir) + `JAVA_HOME` = Android-Studio-jbr, `gradlew :app:assemblePlayDebug` (App-ID `de.danoeh.antennapod.debug`, läuft neben der Original-App).
