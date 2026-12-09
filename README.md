# Zwischenwasser

Kleine Android-App für den Ausgang: Abend starten, und die App erinnert dich in einem festen Takt ans Wassertrinken.
Die Erinnerung kommt als Benachrichtigung aufs Handy und wird über Garmin Connect auf die Fenix gespiegelt.

## Funktionen
- Takt wählbar: alle 20, 30, 45 oder 60 Minuten
- Erinnerung mit Knöpfen "💧 Getrunken" und "🍺 Drink" (auch direkt von der Uhr, je nach Garmin-Einstellung)
- Wasser eingetragen: Timer startet von vorne
- Drink eingetragen (optional): spätestens 10 Minuten später kommt eine Wasser-Erinnerung
- Dauerhafte Status-Benachrichtigung mit Zählern und Schnell-Knöpfen auf dem Sperrbildschirm
- Abend beenden: Zusammenfassung, Historie der letzten Abende
- Abend endet automatisch nach 12 Stunden, Erinnerungen überleben einen Handy-Neustart
- Keine Internetverbindung, keine Werbung, alles bleibt lokal auf dem Handy

## APK bauen

### Variante A: Android Studio (am PC)
1. Ordner in Android Studio öffnen (File > Open), Gradle-Sync abwarten.
2. Build > Build App Bundle(s) / APK(s) > Build APK(s).
3. Die APK liegt in `app/build/outputs/apk/debug/app-debug.apk`.

Oder im Terminal: `./gradlew assembleDebug` (Windows: `gradlew.bat assembleDebug`).

### Variante B: GitHub (ohne etwas zu installieren)
1. Neues privates Repo erstellen und diesen Ordner hochladen.
2. Unter "Actions" läuft der Workflow "APK bauen" automatisch.
3. Nach ca. 3 Minuten unten beim Lauf das Artefakt "Zwischenwasser-APK" herunterladen.

## Auf dem Handy
1. APK aufs Handy, öffnen, "Aus dieser Quelle erlauben" bestätigen.
2. Beim ersten Start Benachrichtigungen erlauben. Falls die App oben einen roten Hinweis zeigt, antippen und "Wecker und Erinnerungen" erlauben (sonst kommen Erinnerungen evtl. ein paar Minuten zu spät).
3. Garmin Connect > Gerät > Benachrichtigungen > App-Benachrichtigungen: sicherstellen, dass Zwischenwasser erlaubt ist.
4. Tipp: In den Akku-Einstellungen von Android die App auf "Nicht eingeschränkt" stellen.
