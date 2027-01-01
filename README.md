# BeatForge 2

Musik bauen auf dem Handy (Android, optimiert für das Galaxy Z Fold) und auf dem Mac – mit derselben Oberfläche.

## Aufbau

- `shared/kotlin` – alles Gemeinsame: `sound` (Klangerzeuger, Effekte), `song` (Datenmodell, Komponist, Arrangeur, Speichern, Umzug alter Projekte), `engine` (Sequencer, Mischung, Export), `studio` (App-Logik), `ui` (Oberfläche)
- `app` – Android-Hülle (Ton, Mikrofon, Dateien)
- `desktop` – Mac-Hülle; `mac-paket.py` macht aus dem gebauten Programm eine DMG
- `shots` – bedient die Oberfläche automatisch in drei Bildschirmgrößen und macht Bilder davon

## Bauen

Jeder Stand auf `main` wird in der Cloud gebaut; APK und Programm liegen danach im Zweig `apk`.
Die Mac-DMG entsteht daraus mit `python3 desktop/mac-paket.py BeatForge.jar ausgabe/`.

Die Schrift Barlow Semi Condensed steht unter der SIL Open Font License 1.1.
