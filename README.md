<h1 align="center"><img src="docs/kopf.png" width="100%" alt="Umme Ecke: Einfach loslaufen. Android-App für Berlin. Daneben die Startseite mit Karte und Ortsvorschlag und der Kompass mit Abbiegepfeil"></h1>

<div align="center">

**Ein Pfeil führt dich zu Fuß zum nächsten Späti, zur nächsten Bar oder zum nächsten Essen.**

<a href="https://timhoetzel.github.io/aktivitaeten-berlin/demo/"><img src="docs/bilder/demo.png" width="300" alt="Demo zum Anklicken"></a>

<sub>Öffnet sich direkt im Browser, ohne Installation. Alle Orte darin sind erfunden.</sub>

</div>

## Eine Farbe pro Art

<img src="docs/bilder/arten.png" width="100%" alt="Farbige Felder: Späti gelb, Essen rot, Bar lila, Café braun, Kultur violett, Natur hellgrün, Spiel orange, Eislaufen hellblau, Baden petrol">

Ein Pfeil, immer nur der nächste Schritt, keine Kosten. Eislaufen und Baden erscheinen nur, wenn die Jahreszeit passt.

## Was die App kann

| Funktion | Was sie macht |
| :--- | :--- |
| **Ein Vorschlag, ein Tipper** | Unter der Karte steht, was zu Uhrzeit und Jahreszeit passt. „Loslaufen“ genügt. Passt es dir nicht, wisch es zur Seite oder tipp auf „Andere Idee“. |
| **Nur Offenes** | Die App schickt dich nirgendwohin, wo gerade zu ist. Bei geschlossenen Orten steht, wann sie wieder öffnen. |
| **Wegführung** | „300 m, links abbiegen“. Der Pfeil dreht sich mit wie ein Kompass. |
| **Deine Orte** | Spätis, Bars, Cafés, Essen und Natur trägst du selbst ein. So stehen dort nur Orte, die du gut findest. Kultur, Spiel, Eislaufen, Baden und Veranstaltungen aus ganz Berlin blendest du mit einem Tipp dazu. Deine Orte bleiben auf deinem Handy und lassen sich als Datei sichern. |
| **Filter** | Zeigt nur, was offen hat, was 1, 2, 5 oder 10 km um dich liegt oder was innerhalb der Ringbahn ist. Alles lässt sich kombinieren. |
| **Heute los** | Veranstaltungen in Berlin. |
| **Glücksrad** | Wenn du dich nicht entscheiden kannst. Es zeigt Ideen, die gerade passen, oder nur die Arten, auf die du Lust hast. |
| **Zufallstour** | Drei geheime Stationen zu Fuß. Bei der Ankunft deckt sich eine Karte mit Infos und Empfehlung auf. |
| **Kiez-Tour** | Bis zu sechs Stationen mit Geschichten rund um den Boxhagener Platz. |

<img src="docs/bilder/ansichten.png" width="100%" alt="Vier Ansichten: die Karte im dunklen Design mit einer Bar, der Filter mit Umkreis, das Glücksrad und eine aufgedeckte Station der Zufallstour">

Hell oder dunkel richtet sich nach der Einstellung deines Handys.

## Aufbau

```mermaid
%%{init: {"theme": "base", "themeVariables": {"primaryColor": "#14213D", "primaryTextColor": "#FFFFFF", "primaryBorderColor": "#FFC400", "lineColor": "#7A6A20", "clusterBkg": "#FFC400", "clusterBorder": "#FFC400", "titleColor": "#241C00", "edgeLabelBackground": "#14213D", "tertiaryTextColor": "#241C00"}}}%%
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

Gebaut mit Kotlin, Jetpack Compose, MapLibre und OpenStreetMap.

## Bauen und Daten

Der genaue Standort bleibt auf dem Handy. Bauen, Datenquellen und Regeln stehen in [docs/technik.md](docs/technik.md).

<sub>Die Bilder sind nachgezeichnet und zeigen erfundene Orte.</sub>
