# Aktivitäten

Android-App für ein einzelnes Handy: Was passt jetzt, was ist in der Nähe, und in welche Richtung muss ich laufen?

- **Jetzt:** Ideen passend zu Uhrzeit und Monat, z. B. Eislaufen von Dezember bis März.
- **Karte:** Orte in der Nähe als Karte oder Liste, Filter nach Art, Entfernung und „Jetzt geöffnet“.
- **Kompass:** Die Nadel zeigt per Luftlinie zum nächsten Ort. Dazu „Auf gut Glück“ und Orte auf dem Weg. Keine Navigation.

## Bauen

JDK 21 und Android-SDK 36 nötig, `JAVA_HOME` muss auf das JDK zeigen.

```
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## Dienste und Regeln (geprüft am 24.12.2026)

| Dienst | Wofür | Regeln |
|---|---|---|
| [OpenFreeMap](https://openfreemap.org/tos/) | Kartenbild | gratis, ohne Schlüssel und Anfragelimit, Quellenangabe Pflicht, kein automatisches Absaugen |
| [Postpass](https://postpass.geofabrik.de/) (Geofabrik) | Orte aus OpenStreetMap | gratis, Apps erlaubt mit eigenem User-Agent, wenig Anfragen und Zwischenspeichern; nicht für den Massenmarkt, keine Garantie |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) | Daten | ODbL, Quellenangabe Pflicht |

Der bekannte Dienst overpass-api.de rät Apps ausdrücklich ab und wird deshalb nicht genutzt.

## Standort

Der genaue Standort bleibt auf dem Handy. Postpass bekommt nur ein Rechteck um einen auf rund 2 km gerundeten Punkt,
OpenFreeMap die angesehenen Kartenkacheln. Orte werden neu geladen, wenn sie älter als eine Woche sind oder man sich
mehr als 3 km vom letzten Bereich entfernt. Die letzte Ladung bleibt offline nutzbar. Keine Analyse, kein Backup.

## Eisbahnen

`app/src/main/assets/eisbahnen.json` ist von Hand recherchiert, mit Quelle und Prüfdatum. Die Termine gelten nur für den
Winter 2026/27. Für den nächsten Winter die Datei neu prüfen, bis dahin zeigt die App „Öffnungszeiten unbekannt“.
