# BeatForge

Musik-App für Android (getestet für große Displays wie das Galaxy Z Fold): Generator für neun Stile (House, Tech House, Deep House, Progressive House, Melodic House, Techno, Melodic Techno, Trance, Ambient), Step-Sequencer, Song-Aufbau mit Phrasen-Hilfe, Gesangsaufnahme mit Stimm-Modulator, Klavier mit Akkord-Automatik und Arpeggiator, Mixer, Automation und WAV-Export.

## Bauen

1. Ordner `BeatForge` in Android Studio öffnen (File → Open).
2. Gradle-Sync abwarten (lädt beim ersten Mal die Bibliotheken).
3. Handy per USB verbinden, oben das Gerät wählen, auf ▶ Run tippen.

Voraussetzungen: aktuelles Android Studio, Android 10 oder neuer auf dem Handy.

## Bauen ohne Rechner (GitHub)

1. Projekt in ein GitHub-Repository hochladen (Branch `main`).
2. Unter „Actions“ läuft der Ablauf „APK bauen“ automatisch.
3. Nach dem Lauf im Ergebnis das Artefakt „BeatForge-APK“ herunterladen, entpacken und die APK auf dem Handy installieren.

## Mac-Fassung

Dieselbe App läuft als Mac-Programm (Modul `desktop`). Auf GitHub unter „Actions“ den Ablauf „Mac-App bauen (DMG)“ von Hand starten; das Artefakt „BeatForge-Mac“ enthält die DMG-Datei.

## Aufbau des Codes

- `engine/` – reine Kotlin-Klangerzeugung ohne Android-Abhängigkeit
  - `Model.kt` Projekt, Patterns, Song-Abschnitte, Speichern/Laden
  - `Generator.kt` Regeln für die automatisch erzeugten Patterns
  - `Synth.kt` Drums, Synthesizer-Stimmen, Filter, Hall, Delay, Chorus, Tonhöhen-Verschieber
  - `Engine.kt` Sequencer, Mixer, Automation, Keyboard, Master
  - `PhraseHelper.kt` Song-Vorlagen und Tipps zum Aufbau
  - `WavExport.kt` Offline-Export (16/24 Bit)
- `core/` App-Logik (Zustand, Undo, Projekte, Export) und die Schnittstelle `Platform` – gemeinsam für Android und Mac
- `Audio.kt`, `AndroidPlatform.kt` Android-Teile: Wiedergabe, Mikrofon, Speichern, Teilen
- `desktop/` Mac-Teile: Fenster, Wiedergabe und Mikrofon über Java Sound, Dateien
- `ui/` Oberfläche (Jetpack Compose)

## Stand

Die Klang-Engine wurde am Rechner kompiliert und mit Test-Renderings geprüft. Die Android-Oberfläche wurde noch nicht auf einem Gerät gebaut – Fehlermeldungen beim ersten Build bitte zurückmelden.
