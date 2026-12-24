# Aktivitäten

Android-App für ein einzelnes Handy: Was passt jetzt, was ist in der Nähe, und in welche Richtung muss ich laufen?

- **Startseite:** Ein Farbschild mit Pfeil. Er zeigt per Luftlinie zum Ziel, die Farbe steht für die Art. Keine Navigation.
- **Schilder unten:** „Passt jetzt“ (Ideen nach Uhrzeit und Monat), „Heute los“ (Veranstaltungen), Späti, Bar, Essen, Café,
  Gemerkt, Kultur, Natur, Spiel & Sauna. Eislaufen gibt es von Dezember bis März, Baden von Mai bis September.
- **Karte:** Orte des gewählten Schilds als Karte oder Liste, auf Wunsch nur offene.
- Dazu ein Glücksrad mit Ideen, die gerade passen, Orte auf dem Weg und eine Merkliste.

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
| [kulturdaten.berlin](https://kulturdaten.readme.io/) | Veranstaltungen | gratis, ohne Schlüssel, CC BY |
| berlin.de, Märkte und Feste | Straßenfeste, Weihnachtsmärkte | offene JSON-Listen, Lizenz nicht geprüft |
| Android-Geocoder (Google) | Veranstaltungsadressen in Punkte umwandeln | jede Adresse nur einmal |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) | Daten | ODbL, Quellenangabe Pflicht |

Der bekannte Dienst overpass-api.de rät Apps ausdrücklich ab und wird deshalb nicht genutzt.

## Standort

Der genaue Standort bleibt auf dem Handy. Postpass bekommt nur ein Rechteck um einen auf rund 2 km gerundeten Punkt,
OpenFreeMap die angesehenen Kartenkacheln. Orte werden neu geladen, wenn sie älter als eine Woche sind oder man sich
mehr als 3 km vom letzten Bereich entfernt. Die letzte Ladung bleibt offline nutzbar. Keine Analyse, kein Backup.

Veranstaltungen werden einmal am Tag für ganz Berlin geladen, ohne eigenen Standort. Die Merkliste liegt nur auf dem Handy
und geht beim Deinstallieren verloren.

## Eisbahnen

`app/src/main/assets/eisbahnen.json` ist von Hand recherchiert, mit Quelle und Prüfdatum. Die Termine gelten nur für den
Winter 2026/27. Für den nächsten Winter die Datei neu prüfen, bis dahin zeigt die App „Öffnungszeiten unbekannt“.

## Schrift und Symbole

Barlow Condensed (SIL OFL, `app/src/main/assets/barlow_OFL.txt`) und [Tabler Icons](https://tabler.io/icons) (MIT).
