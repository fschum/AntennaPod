# PodManager (Fork von AntennaPod) – offene Arbeiten

Stand: 2026-12-16 · Branch `kategorien` · Play: **PodManager**, Paket `app.podmanager`, Version **1.0.1** im internen Test

Ziel: Podcasts überall nach Kategorien (= AntennaPod-Tags) und Bedienung wie BeyondPod.

## Erledigt
- Abos nach Kategorie gruppiert (einklappbar), Drag & Drop zwischen Kategorien
- Inbox: Kategorie-Chips mit Zähler, gruppiert; „Neue Episoden einer Kategorie → Warteschlange“
- Tag-Dialog mit Chips, Podcast-Seite zeigt Tags, Queue-Badge auf Abos, Bildgröße in Listen
- BeyondPod-Stil: „Was zu spielen“, SmartPlays (Regel-Spiellisten), Abo-Zeile „N neu · Datum“
- Play spielt sofort ohne Rückfrage (Stream/Download, WLAN/mobil); gespielte Downloads werden gelöscht, gespielte Episoden ausgegraut
- Android Auto: Reiter Was zu spielen / Spielliste / SmartPlays / Feeds (Kategorien → Podcasts → Episoden)
- Eigener Name „PodManager“, Paket `app.podmanager`, eigenes Icon, minSdk 26
- Update-Prüfung beim App-Start (Play In-App-Update-API, Hinweis „Neue Version verfügbar – Aktualisieren“)
- Play: 1.0.0 von Hand hochgeladen, 1.0.1 per API im internen Test

## Offen
- Auf dem Handy testen (Play-Installation), Android Auto im echten Auto
- Update-Hinweis mit 1.0.2 im Store prüfen
- Store-Eintrag fertigstellen: Beschreibung, Screenshots, Datenschutzerklärung, Inhaltseinstufung, Datensicherheit
- Name: PODMANAGER® ist ein Warenzeichen von Viatris, ähnliche App-Namen existieren → bei Problemen umbenennen
- Abgleich mit BeyondPod: Feed-Ansicht „Meine Episoden“ ▾ mit MB, Playlist-Seitenpanel
- Quellcode muss öffentlich bleiben (GPL-3.0); **keine PRs an upstream** AntennaPod

## Build & Release
- `JAVA_HOME` = Android-Studio-jbr; Debug: `gradlew :app:assemblePlayDebug` (`app.podmanager.debug`)
- Release: versionCode/versionName in `app/build.gradle` erhöhen (versionCode ≥ 3130000 lassen), `gradlew :app:bundlePlayRelease`
- Upload-Schlüssel außerhalb des Repos (Gradle-Property `podmanager.keystore`)
