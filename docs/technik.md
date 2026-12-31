# Technik

## Bauen

JDK 21 und Android-SDK 36 nötig, `JAVA_HOME` muss auf das JDK zeigen.

```
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Auf dem Handy liegen zwei Apps nebeneinander, jede mit eigenen Orten:

| App | Kennung | Bauen | Inhalt |
|---|---|---|---|
| Umme Ecke | `de.aktivitaeten.app` | `./gradlew assembleStabil`, ergibt `stabil/app-stabil.apk` | nur Stand von `main` |
| Umme Ecke Test | `de.aktivitaeten.app.test` | `./gradlew assembleDebug` | neue Features aus Branches |

Nur überschreiben (`install -r`), nie deinstallieren: Sonst sind die gespeicherten Orte weg.

## Dienste und Regeln (geprüft am 24.12.2026)

| Dienst | Wofür | Regeln |
|---|---|---|
| [OpenFreeMap](https://openfreemap.org/tos/) | Kartenbild | gratis, ohne Schlüssel und Anfragelimit, Quellenangabe Pflicht, kein automatisches Absaugen |
| [Postpass](https://postpass.geofabrik.de/) (Geofabrik) | Orte und Fußwege aus OpenStreetMap | gratis, Apps erlaubt mit eigenem User-Agent, wenig Anfragen und Zwischenspeichern; nicht für den Massenmarkt, keine Garantie |
| [kulturdaten.berlin](https://kulturdaten.readme.io/) | Veranstaltungen | gratis, ohne Schlüssel, CC BY |
| berlin.de, Märkte und Feste | Straßenfeste, Weihnachtsmärkte | offene JSON-Listen, Lizenz nicht geprüft |
| Android-Geocoder (Google) | Veranstaltungsadressen in Punkte umwandeln, „Adresse suchen“ beim Eintragen | jede Veranstaltungsadresse nur einmal; beim Eintragen nur der getippte Text, nie der Standort |
| [OpenStreetMap](https://www.openstreetmap.org/copyright) | Daten | ODbL, Quellenangabe Pflicht |

Der bekannte Dienst overpass-api.de rät Apps ausdrücklich ab und wird deshalb nicht genutzt.

## Standort

Der genaue Standort bleibt auf dem Handy. Postpass bekommt nur ein Rechteck um einen auf rund 2 km gerundeten Punkt,
OpenFreeMap die angesehenen Kartenkacheln. Orte werden neu geladen, wenn sie älter als eine Woche sind oder man sich
mehr als 3 km vom letzten Bereich entfernt. Die letzte Ladung bleibt offline nutzbar. Keine Analyse, kein Backup.

Bei 10 km Umkreis oder „Alles“ lädt die App zusätzlich Kultur, Natur, Eisbahnen, Baden und Spiel für ganz Berlin und Umland
(etwa 1 MB, höchstens einmal pro Woche, `stadt.txt`). Diese Anfrage ist immer gleich und enthält keinen Standort.

Veranstaltungen werden einmal am Tag für ganz Berlin geladen, ohne eigenen Standort. Die erkundeten Orte liegen nur
auf dem Handy und gehen beim Deinstallieren verloren.

## Seitenablauf

- Die Karte ist die Startseite. Unten stehen immer Karte, Rad, Tour und Profil, nur beim Kompass nicht.
- „Loslaufen“ öffnet überall den Kompass mit einem festen Ziel, „Zur Karte“ beendet ihn. Die Zurück-Geste führt von jeder Seite zur Karte.
- Ort-Details sind ein Blatt über der Seite, von der man kommt. Die Zurück-Geste schließt zuerst das Blatt.
- Unter der Karte steht der erste passende Vorschlag zur gewählten Art, bei laufender Tour die aktuelle Station. Tippen oder Ziehen am Griff verkleinert ihn auf den Namen.
- „Andere Idee“ oder ein Wisch zur Seite bringt nur Orte, zu denen man jetzt loslaufen kann: zufällig eine andere Art, bei gewählter Art den nächsten Ort („Andere Bar“). Gibt es keinen, fehlt der Knopf und das Blatt federt zurück.
- Jeder Tipp auf „Alle“ schlägt zufällig eine andere Art vor. Erst wenn alle dran waren, wiederholt sich eine, dann mit dem nächsten Ort. Zur Wahl stehen alle Arten der Jahreszeit, in denen man etwas erkundet hat, auch nachts. Die Karte zeigt dabei alle erkundeten Orte. Ist eine Art gewählt, werden die übrigen erkundeten zu kleinen Punkten.
- Hat eine Art gerade nichts offen, steht im Blatt „hat gerade zu“ mit der nächsten Öffnung und „Details“ statt „Loslaufen“.
- Wählt man eine Art ohne Ort im Bild, zoomt die Karte bis zum nächsten heraus.

## Umkreis und Ring

Der runde Filterknopf oben links auf der Karte öffnet „Nur was offen hat“, „Nur im Ring“ und den Umkreis: 1, 2, 5, 10 km oder „Alles“.
Ring und Umkreis bleiben gespeichert. Ein roter Punkt am Knopf zeigt, dass ein Filter an ist.

- Gerechnet wird Luftlinie ab dem Standort. Die blaue Fläche endet bei „Nur im Ring“ an der Ringbahn. „Alles“ mit „Nur im Ring“ ist der ganze Ring.
- Karte, „Alle“ und Glücksrad nehmen nur Orte aus der Fläche, auch bei eigenen Orten. Die Tour bleibt davon unberührt.
- „Nur im Ring“ blendet nur aus und bringt nie Orte dazu. Der gezeigte Vorschlag bleibt stehen, solange er in der Fläche liegt. Wer zurückschaltet, bekommt den vorigen Vorschlag und Kartenausschnitt wieder.
- Arten, die es nur außerhalb gibt, bleiben in der Leiste. Am Rad stehen sie grau mit „nicht im Umkreis“.
- Reicht der Umkreis nicht bis in den Ring, bietet das Blatt „Ganzen Ring zeigen“ an.
- Die Ringlinie liegt als `assets/ringbahn.txt` bei: einmalig aus OpenStreetMap (Linie S41), auf 5 m vereinfacht.

## Was erscheint und was vorgeschlagen wird

Späti, Bar, Essen, Café und Natur erscheinen nur, wenn man den Ort selbst gespeichert hat. Fremde Veranstaltungen, Eisbahnen,
Kultur-, Spiel- und Badeorte erscheinen erst, wenn man ihre Art oben auf der Karte antippt. „Alle“, „Erkundet“, „auf dem Weg“ und das Glücksrad
zeigen nur Erkundetes. Nur die Zufallstour nimmt weiter auch fremde Orte der gewählten Arten. Die übrigen
geladenen Lokale und Parks findet nur die Suche beim Eintragen.

Karte (Vorschlag), Kompass, Glücksrad und Zufallstour schlagen nichts vor, was gerade zu hat. Als Punkt bleibt es auf der Karte.

- Erst kommt sicher Offenes bis 35 km Entfernung, dann Orte mit unbekannten Zeiten, und die nur zur üblichen Uhrzeit (Café bis 17 Uhr, Bar ab 18 Uhr).
- Bei Späti, Bar, Essen, Café und Natur kommen zuerst Orte bis 5 km. Weiter entfernte bis 35 km folgen nur, wenn dort nichts passt.
  Die Zufallstour bleibt bei ihrer Laufweite.
- Parks ohne eingetragene Zeiten haben immer offen, eingetragene gelten. Badestellen und Tischtennisplatten ohne Zeiten gelten beim Vorschlagen als offen. Als „Passt jetzt“ und am Rad kommen sie nur bei Tageslicht. Über „Alle“ und den eigenen Knopf gibt es sie auch nachts. Parks kommen am Rad nicht vor.
- Die Leiste der Karte zeigt immer alle Arten der Jahreszeit, zu denen es Orte gibt, auch fremde. Am Rad stehen nur Arten mit erkundeten Orten, geschlossene sind grau und nicht wählbar.
- Saunen lädt und zeigt die App nicht. Eine selbst gespeicherte bleibt.
- Vorstellungen (bis 5 Stunden oder ohne bekanntes Ende) fallen ab Beginn heraus, Ausstellungen und Märkte erst am Ende.
- Kinos und Theater aus OpenStreetMap haben keine Anfangszeiten, dort zählen nur die Öffnungszeiten.

## Wegführung

Die Route rechnet das Handy selbst. Dafür lädt es einmal alle Fußwege rund 4 km um den gerundeten Standort (gut 1 MB) und
behält sie 30 Tage in `wege.txt`, danach geht es auch offline. Kein Dienst erfährt den genauen Standort oder das Ziel. Neu geladen wird,
wenn man sich mehr als 2 km von der Mitte entfernt und eine Führung offen ist.

- Angezeigt wird nur der nächste Schritt. Der Schaft des Pfeils zeigt, wo es jetzt langgeht, die Spitze knickt in die Abbiegerichtung.
- Unter 35° ist es eine Kurve und kein Abbiegen. Knicke im Abstand unter 25 m zählen als einer, die Straßenseite zu wechseln also nicht.
- Gehwege ohne Namen bekommen den Namen der Straße, neben der sie laufen.
- Wer mehr als 30 bis 60 m vom Weg abkommt, je nach Genauigkeit des Standorts, bekommt eine neue Route.
- Solange die App offen ist, nutzt sie den genauen Standort (GPS). Das kostet mehr Akku als vorher.
- Ohne Wegenetz oder bei Zielen außerhalb zeigt der Pfeil die Luftlinie, und der Text sagt es dazu.
- Nicht bekannt sind Baustellen, Ampeln und gesperrte Wege, die in OpenStreetMap fehlen.

## Erkundete Orte

Gespeicherte Orte gelten als erkundet und gut, egal von wem der Tipp kam. Sie sind empfehlenswerter als unbekannte:
Beim Kompass und bei „Passt jetzt“ dürfen sie bis zu 1 km weiter weg sein, Glücksrad und Zufallstour nehmen sie bei jedem
zweiten Los zuerst. Geschlossenes bleibt außen vor.
Teilen mit anderen gibt es nicht.

Eintragen geht per Suche in den geladenen Orten, per Adresse oder am eigenen Standort. Name, Art und Notiz bleiben, wie man sie
speichert, die Öffnungszeiten kommen frisch aus den geladenen Daten.

## Profil

Name und Bild liegen nur auf dem Handy, ein Konto gibt es nicht. Das Bild kommt aus der Fotoauswahl
von Android oder der Kamera-App, beides ohne Berechtigung für Fotos oder Kamera. Gespeichert wird ein Quadrat aus der Mitte mit
1080 Pixeln, ohne Aufnahmeort. „Teilen“ gibt der gewählten App über einen `FileProvider` nur eine Kopie dieses Bilds frei.

„Orte als Datei sichern“ schreibt alle eigenen Orte als JSON in
eine selbst gewählte Datei. „Orte aus Datei holen“ ergänzt nur fehlende Orte und ändert oder löscht nichts.

## Zufallstour

Drei Stationen mit höchstens 2, 4 oder 6 km Fußweg (Luftlinie mal 1,3), voraussichtlich offen bei der Ankunft. Eine Station
gilt ab 40 m als erreicht, wenn der Standort auf 50 m genau ist, sonst per Knopf „Ich bin da“. Das geht nur bei offener App.
Die laufende Tour liegt bis zu 12 Stunden in `tour.json` auf dem Handy und enthält nur Stationen, nie den eigenen Weg.
Die Empfehlungen sind allgemeine Vorschläge je Art und Orte im Umkreis von 300 m, keine Bewertungen.

## Kiez-Tour

`app/src/main/assets/kiez_boxhagener_platz.json` enthält 11 von Hand recherchierte Stationen mit eigenen Texten, Quellen und
Prüfdatum. Je Tour werden bis zu 6 zum Thema gelost und nach dem kürzesten Weg geordnet, Stationen unter 120 m Abstand
kommen nie zusammen vor. Alles läuft offline. Orte des Gedenkens (`ruhig`) erscheinen ohne Spielkarte, Drehung und Vibration.

## Eisbahnen

`app/src/main/assets/eisbahnen.json` ist von Hand recherchiert, mit Quelle und Prüfdatum. Die Termine gelten nur für den
Winter 2026/27. Für den nächsten Winter die Datei neu prüfen, bis dahin zeigt die App „Öffnungszeiten unbekannt“.

## Schrift und Symbole

Barlow Condensed (SIL OFL, `app/src/main/assets/barlow_OFL.txt`) und [Tabler Icons](https://tabler.io/icons) (MIT).
