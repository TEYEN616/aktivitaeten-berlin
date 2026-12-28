<div align="center">

<img src="docs/icon.png" width="96" alt="">

# Aktivitäten

**Ein Pfeil führt dich zu Fuß zum nächsten Späti, zur nächsten Bar oder zum nächsten Essen.**

<img alt="Kotlin" src="https://img.shields.io/badge/Kotlin-14213D?style=for-the-badge&logo=kotlin&logoColor=white">
<img alt="Jetpack Compose" src="https://img.shields.io/badge/Jetpack_Compose-14213D?style=for-the-badge&logo=jetpackcompose&logoColor=white">
<img alt="MapLibre" src="https://img.shields.io/badge/MapLibre-14213D?style=for-the-badge&logo=maplibre&logoColor=white">
<img alt="OpenStreetMap" src="https://img.shields.io/badge/OpenStreetMap-14213D?style=for-the-badge&logo=openstreetmap&logoColor=white">

<br><br>

<img src="docs/kopf.png" width="100%" alt="Drei nachgezeichnete Bildschirme der App mit erfundenen Orten: Startseite mit Vorschlag, Kompass mit Abbiegepfeil und Glücksrad">

</div>

**Mein Gedanke:** Einfach loslaufen statt Karten lesen. Eine Farbe pro Art, ein Pfeil, immer nur der nächste Schritt, keine Kosten.

- **Wohin jetzt?** Beim Öffnen ein Vorschlag, der gerade passt. Einmal tippen und loslaufen
- **Wegführung:** „300 m, links abbiegen“. Der Pfeil dreht sich mit wie ein Kompass und zeigt nur den nächsten Schritt
- **Passt jetzt:** Ideen nach Uhrzeit und Jahreszeit
- **Heute los:** Veranstaltungen in Berlin
- **Glücksrad:** Drehen, wenn du dich nicht entscheiden kannst. Es zeigt Ideen, die gerade passen, oder nur die Arten, auf die du Lust hast
- **Zufallstour:** Drei geheime Stationen zu Fuß. Bei der Ankunft deckt sich eine Spielkarte mit Infos und Empfehlung auf
- **Kiez-Tour:** Bis zu sechs Stationen mit Geschichten rund um den Boxhagener Platz

## Aufbau

```mermaid
flowchart TB
    subgraph H["Auf dem Handy"]
        U["Oberfläche<br/>Pfeil, Karte, Glücksrad"] <--> M["AppModell<br/>hält den Zustand"]
        M --> L["Rechenlogik<br/>Fußweg, Öffnungszeiten, Ideen"]
        M --> O["Ortsdaten"]
        M --> V["Veranstaltungen"]
        M --> G[("Erkundete Orte<br/>nur lokal")]
    end
    O -->|"Bereich, grob gerundet"| P["Postpass<br/>OpenStreetMap"]
    V -->|"ohne Standort"| B["kulturdaten.berlin<br/>und berlin.de"]
    U -->|Kartenkacheln| K["OpenFreeMap"]
```

## Bauen und Daten

Der genaue Standort bleibt auf dem Handy. Bauen, Datenquellen und Regeln stehen in [docs/technik.md](docs/technik.md).

<sub>Das Bild zeigt erfundene Orte.</sub>
