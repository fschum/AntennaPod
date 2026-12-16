# AntennaPod-Fork „Kategorien“ – offene Arbeiten

Stand: 2026-12-16 · Branch `kategorien` (Fork von AntennaPod/AntennaPod, GPL-3.0)

Ziel: Podcasts überall nach Kategorien (= AntennaPod-Tags) und Bedienung wie BeyondPod.

## Erledigt
1. Abos nach Kategorie gruppiert (einklappbar), Drag & Drop zwischen Kategorien
2. Inbox: Kategorie-Chips mit Zähler, gruppiert mit einklappbaren Köpfen
3. „Neue Episoden einer Kategorie → Warteschlange“
- Tag-Dialog mit Chips, Podcast-Seite zeigt Tags, Queue-Badge auf Abos, Bildgröße in Listen
- **BeyondPod-Stil (2026-12-16, zusätzlich zu den AntennaPod-Ansichten):**
  - „Was zu spielen“: Neueste Episoden, Zuletzt gespielt, Favoriten (einklappbar)
  - SmartPlays in der Warteschlange: benannte Regeln (Neueste/Älteste/Zufällige × Anzahl × Podcast oder Kategorie) bauen die Spielliste
  - Abo-Liste: „N neu · Datum der letzten Episode“
  - Play spielt sofort (Stream oder Download, WLAN oder mobil), keine Rückfrage; gespielte Downloads werden gelöscht, gespielte Episoden ausgegraut
  - Android Auto: Reiter Was zu spielen / Spielliste / SmartPlays / Feeds (Kategorien → Podcasts → Episoden); SmartPlay antippen startet die Liste

## Offen
- Auf dem Handy testen (S23+ / SM-S947B), v. a. Android Auto im echten Auto (im Emulator nur per Media-Browser-Test geprüft)
- Abgleich mit BeyondPod: Feed-Ansicht „Meine Episoden“ ▾ mit Größe in MB, Playlist-Seitenpanel, SmartPlay „Feeds aktualisieren“
- Bei Weitergabe: App/Logo umbenennen (Markenrecht AntennaPod), Quellcode öffentlich halten
- **Keine PRs an upstream** (AGENTS.md verlangt triagiertes Issue)

## Build
`local.properties` (sdk.dir) + `JAVA_HOME` = Android-Studio-jbr, `gradlew :app:assemblePlayDebug` (App-ID `de.danoeh.antennapod.debug`, läuft neben der Original-App).
