package de.aktivitaeten.app

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LogikTest {
    private val mitte = Punkt(52.52, 13.405)
    private fun zeit(s: String) = LocalDateTime.parse(s)
    private fun status(z: String?, s: String) = Oeffnungszeiten.lesen(z).status(zeit(s))
    private fun ort(id: String, k: Kategorie, lat: Double, lon: Double, zeiten: String? = null) =
        Ort(id, id, k, Punkt(lat, lon), zeiten)

    @Test fun richtungUndEntfernung() {
        assertEquals(0.0, richtung(mitte, Punkt(52.53, 13.405)), 0.1)
        assertEquals(90.0, richtung(mitte, Punkt(52.52, 13.42)), 0.1)
        assertEquals(180.0, richtung(mitte, Punkt(52.51, 13.405)), 0.1)
        assertEquals(270.0, richtung(mitte, Punkt(52.52, 13.39)), 0.1)
        assertEquals(1112.0, entfernung(mitte, Punkt(52.53, 13.405)), 1.0)
        assertEquals("950 m", entfernungText(951.0))
        assertEquals("1,2 km", entfernungText(1234.0))
        assertEquals("Norden", himmelsrichtung(350.0))
        assertEquals("Südwesten", himmelsrichtung(225.0))
    }

    @Test fun gleicheHimmelsrichtungUeberNord() {
        assertTrue(gleicheRichtung(350.0, 10.0))
        assertFalse(gleicheRichtung(350.0, 20.0))
        assertEquals(20.0, drehung(350.0, 10.0), 1e-9)
        assertEquals(-20.0, drehung(10.0, 350.0), 1e-9)
    }

    @Test fun rundungVerraetNurDenBereich() {
        val a = gerundet(Punkt(52.5201, 13.4051))
        assertEquals(a, gerundet(Punkt(52.5279, 13.4069)))
        assertTrue(entfernung(a, Punkt(52.5201, 13.4051)) < 1600)
    }

    @Test fun aufDemWegNurVorausUndGemischt() {
        val ziel = ort("ziel", Kategorie.BAR, 52.54, 13.405)
        val orte = listOf(
            ziel,
            ort("cafe", Kategorie.CAFE, 52.525, 13.405),
            ort("cafe2", Kategorie.CAFE, 52.526, 13.405),
            ort("dahinter", Kategorie.IMBISS, 52.55, 13.405),
            ort("süden", Kategorie.IMBISS, 52.515, 13.405),
            ort("zu", Kategorie.SPAETI, 52.525, 13.406, "Mo-Su off"),
            ort("museum", Kategorie.KULTUR, 52.53, 13.406),
        )
        val ids = aufDemWeg(orte, mitte, ziel, zeit("2026-11-18T12:00")).map { it.ort.id }
        assertEquals(listOf("cafe", "museum"), ids)
    }

    @Test fun filter() {
        val orte = listOf(
            ort("weit", Kategorie.BAR, 52.60, 13.405, "24/7"),
            ort("unbekannt", Kategorie.BAR, 52.521, 13.405),
            ort("offen", Kategorie.BAR, 52.522, 13.405, "24/7"),
            ort("cafe", Kategorie.CAFE, 52.5201, 13.405, "24/7"),
        )
        val t = zeit("2026-11-18T12:00")
        assertEquals("cafe", filtern(orte, mitte, Filter(), t).first().ort.id)
        assertEquals(listOf("offen", "weit"), filtern(orte, mitte, Filter(Schild.BAR, true), t).map { it.ort.id })
    }

    @Test fun oeffnungszeiten() {
        val bar = "Mo-Th 18:00-02:00; Fr,Sa 18:00-04:00; Su off; PH off"
        assertEquals(Status.OFFEN, status(bar, "2026-11-18T23:00")) // Mittwoch
        assertEquals(Status.OFFEN, status(bar, "2026-11-19T01:59"))
        assertEquals(Status.ZU, status(bar, "2026-11-19T02:00"))
        assertEquals(Status.OFFEN, status(bar, "2026-11-22T03:00")) // Samstagnacht in den Sonntag
        assertEquals(Status.ZU, status(bar, "2026-11-22T20:00"))
        assertEquals(Status.ZU, status(bar, "2026-12-25T20:00")) // Feiertag
        val laden = "Mo-Fr 08:00-12:00,14:00-18:00, Sa 09:00-13:00"
        assertEquals(Status.ZU, status(laden, "2026-11-18T13:00"))
        assertEquals(Status.OFFEN, status(laden, "2026-11-21T10:00"))
        assertEquals("8–12, 14–18 Uhr", Oeffnungszeiten.lesen(laden).heuteText(LocalDate.of(2026, 11, 18)))
        assertEquals("16–18 Uhr oder länger", Oeffnungszeiten.lesen("16:00-18:00+").heuteText(LocalDate.of(2026, 11, 18)))
        assertEquals("ab 19 Uhr", Oeffnungszeiten.lesen("19:00+").heuteText(LocalDate.of(2026, 11, 18)))
        assertEquals(Status.OFFEN, status("10:00-24:00", "2026-11-18T23:59"))
        assertEquals(Status.OFFEN, status("Fr-Mo 10:00-12:00", "2026-11-22T11:00"))
    }

    @Test fun unbekanntStattGeraten() {
        val t = "2026-11-18T12:00"
        for (z in listOf(null, "", "nach Vereinbarung", "Mo-Fr sunrise-sunset", "Apr-Oct 10:00-18:00", "Mo[1] 10:00-12:00", "25:00-26:00", "\"auf Anfrage\"")) {
            assertEquals("$z", Status.UNBEKANNT, status(z, t))
        }
        // Feiertag ohne Angabe und offenes Ende sind ebenfalls nicht sicher.
        assertEquals(Status.UNBEKANNT, status("Mo-Su 08:00-20:00", "2026-12-25T12:00"))
        assertEquals(Status.UNBEKANNT, status("Mo-Su 18:00+", "2026-11-18T20:00"))
        assertEquals(Status.ZU, status("Mo-Su 18:00+", "2026-11-18T17:00"))
        assertEquals(Status.OFFEN, status("24/7", "2026-12-25T03:00"))
    }

    @Test fun feiertage() {
        assertEquals(LocalDate.of(2027, 3, 28), ostersonntag(2027))
        assertEquals(FeiertagsArt.UEBERALL, feiertagsArt(LocalDate.of(2027, 3, 26)))
        assertEquals(FeiertagsArt.REGIONAL, feiertagsArt(LocalDate.of(2027, 3, 8)))
        assertEquals(FeiertagsArt.KEINER, feiertagsArt(LocalDate.of(2026, 12, 24)))
        assertTrue(sonderzeitenWahrscheinlich(LocalDate.of(2026, 12, 24)))
    }

    @Test fun ideenNachJahreszeitUndUhrzeit() {
        fun titel(s: String) = IDEEN.filter { it.passt(zeit(s)) }.map { it.titel }
        assertTrue("Eislaufen gehen" in titel("2026-12-01T09:00"))
        assertTrue("Eislaufen gehen" in titel("2027-03-31T20:59"))
        assertFalse("Eislaufen gehen" in titel("2027-04-01T12:00"))
        assertFalse("Eislaufen gehen" in titel("2026-11-30T12:00"))
        assertFalse("Eislaufen gehen" in titel("2026-12-24T22:00"))
        assertTrue("Baden gehen" in titel("2027-07-10T12:00"))
        assertTrue("In eine Bar" in titel("2026-12-24T23:59"))
        assertTrue("In eine Bar" in titel("2026-12-25T00:00"))
        assertFalse("In eine Bar" in titel("2026-12-25T03:00"))
        for (h in 0..23) assertTrue("Stunde $h", titel("2026-12-24T%02d:30".format(h)).isNotEmpty())
        val nurWinterabend = Idee("x", "", Kategorie.BAR, 20, 3, setOf(12))
        assertTrue(nurWinterabend.passt(zeit("2027-01-01T02:00")))
        assertFalse(nurWinterabend.passt(zeit("2026-12-01T02:00")))
    }

    @Test fun vorschlagNimmtOffeneOrteZuerst() {
        val orte = listOf(
            ort("nah", Kategorie.BAR, 52.521, 13.405),
            ort("offen", Kategorie.BAR, 52.53, 13.405, "24/7"),
            ort("zu", Kategorie.BAR, 52.5201, 13.405, "Mo-Su off"),
        )
        fun bar(o: List<Ort>) = vorschlaege(o, mitte, zeit("2026-11-18T21:00")).first { it.idee.kategorie == Kategorie.BAR }.ort?.id
        assertEquals("offen", bar(orte))
        // Sicher Offenes geht vor, auch wenn es weiter weg ist. Bars über 5 km kommen erst, wenn keine nähere passt.
        assertEquals("offen", bar(orte.map { if (it.id == "offen") it.copy(punkt = Punkt(52.56, 13.405)) else it }))
        assertEquals("nah", bar(orte.map { if (it.id == "offen") it.copy(punkt = Punkt(52.58, 13.405)) else it }))
        assertEquals("nah", bar(orte.filter { it.id != "offen" }))
        assertEquals("offen", bar(orte.filter { it.id == "offen" }.map { it.copy(punkt = Punkt(52.58, 13.405)) }))
    }

    @Test fun erkundetesHatVorrang() {
        val jetzt = zeit("2026-11-18T21:00")
        val nah = ort("nah", Kategorie.BAR, 52.521, 13.405, "24/7") // 110 m
        val gut = ort("gut", Kategorie.BAR, 52.528, 13.405, "24/7") // 890 m
        fun bar(o: List<Ort>, erkundet: Set<String>) = vorschlaege(o, mitte, jetzt, erkundet).first { it.idee.kategorie == Kategorie.BAR }.ort?.id
        assertEquals("nah", bar(listOf(nah, gut), emptySet()))
        assertEquals("gut", bar(listOf(nah, gut), setOf("gut")))
        // Mehr als 1 km Umweg ist es nicht wert, und Geschlossenes hilft niemandem.
        assertEquals("nah", bar(listOf(nah, gut.copy(punkt = Punkt(52.531, 13.405))), setOf("gut")))
        assertEquals("nah", bar(listOf(nah, gut.copy(zeiten = "Mo-Su off")), setOf("gut")))
        // Die Liste bleibt nach echter Entfernung sortiert.
        assertEquals(listOf("nah", "gut"), filtern(listOf(gut, nah), mitte, Filter(Schild.BAR), jetzt, setOf("gut")).map { it.ort.id })
        // Auf dem Weg steht je Art der erkundete Ort.
        val ziel = ort("ziel", Kategorie.KULTUR, 52.54, 13.405)
        assertEquals(listOf("nah"), aufDemWeg(listOf(nah, gut, ziel), mitte, ziel, jetzt).map { it.ort.id })
        assertEquals(listOf("gut"), aufDemWeg(listOf(nah, gut, ziel), mitte, ziel, jetzt, gemerkt = setOf("gut")).map { it.ort.id })
    }

    @Test fun losZiehtErkundetesOefterAberNichtImmer() {
        val zahlen = (1..20).toList()
        fun quote(erkundet: Set<Int>) = (1..2000).count { mischen(zahlen, kotlin.random.Random(it)) { z -> z in erkundet }.first() == 7 } / 2000.0
        assertTrue(quote(setOf(7)) in 0.45..0.60)
        assertTrue(quote(emptySet()) in 0.02..0.09)
        assertEquals(zahlen, mischen(zahlen) { it == 7 }.sorted())
        // Auch die Zufallstour kommt öfter an erkundeten Orten vorbei.
        val orte = (0 until 100).map { ort("o$it", Kategorie.BAR, 52.512 + (it / 10) * 0.002, 13.39 + (it % 10) * 0.0035, "24/7") }
        val gut = setOf("o33", "o47", "o62", "o76")
        fun treffer(erkundet: Set<String>) = (1..200).sumOf { saat ->
            tourPlanen(orte, setOf(Schild.BAR), erkundet, mitte, 4, zeit("2027-01-13T21:00"), kotlin.random.Random(saat))!!.stationen.count { it.id in gut }
        }
        val mit = treffer(gut)
        assertTrue("$mit", mit > 3 * treffer(emptySet()) && mit < 600)
    }

    private val boxi = kiezLesen(File("src/main/assets/kiez_boxhagener_platz.json").readText())

    @Test fun recherchierteKiezStationen() {
        assertEquals(11, boxi.stationen.map { it.id }.toSet().size)
        assertEquals(3, boxi.stationen.count { it.kiez!!.ruhig })
        val platz = boxi.stationen.first { it.id == "kiez/boxhagener-platz" }.punkt
        for (o in boxi.stationen) {
            val k = o.kiez!!
            assertTrue(o.id, entfernung(platz, o.punkt) < 800)
            assertTrue(o.id, k.themen.isNotEmpty() && k.tipp.isNotBlank() && o.info!!.length in 100..300)
            assertTrue(o.id, k.quellen.isNotEmpty() && k.quellen.all { it.name.isNotBlank() && it.url.startsWith("https://") })
            // Speichern und Neustart behalten Text und Quellen.
            assertEquals(o, ortLesen(j(ortSchreiben(o).toString())))
        }
        // Ein später gestrichenes Thema darf die Datei der gespeicherten Orte nicht unlesbar machen.
        assertTrue(kiezinfoLesen(j("""{"themen":["GIBTSNICHT"]}""")).themen.isEmpty())
    }

    @Test fun kiezTour() {
        for (thema in listOf(null) + Thema.entries) for (saat in 1..60) for (start in listOf(boxi.stationen[0].punkt, mitte)) {
            val t = kiezTourPlanen(boxi, thema, emptySet(), start, kotlin.random.Random(saat))
            assertEquals("$thema", if (thema == Thema.KULTUR) 3 else 6, t.stationen.size)
            assertTrue(t.stationen.all { thema == null || thema in it.kiez!!.themen })
            assertFalse(t.stationen.map { it.name }.containsAll(listOf("Mainzer Straße", "Verheißungskirche")))
            // Ab der ersten Station bleibt es ein Spaziergang.
            assertTrue(weglaenge(t.station.punkt, t.stationen) * UMWEG < 3500)
            assertTrue(weglaenge(start, t.stationen) <= weglaenge(start, t.stationen.reversed()))
            assertEquals(t, tourLesen(tourSchreiben(t)))
        }
        // Die nächste Station wird nie getauscht, auch nachts nicht.
        val t = kiezTourPlanen(boxi, null, emptySet(), mitte, kotlin.random.Random(1))
        val bar = ort("bar", Kategorie.BAR, t.stationen[1].punkt.lat + 0.001, t.stationen[1].punkt.lon, "24/7")
        val n = weiter(t, listOf(bar), emptySet(), t.station.punkt, zeit("2027-01-13T03:00"))
        assertEquals(t.stationen, n.stationen)
        assertEquals(1, n.stelle)
    }

    /** Gegenstück zum Lesen, wie es der Dienst liefert. */
    private fun linie(vararg p: Punkt): String {
        var lat = 0
        var lon = 0
        fun zahl(n: Int): String {
            var v = if (n < 0) (n shl 1).inv() else n shl 1
            return buildString { while (v >= 32) { append(((v and 31 or 32) + 63).toChar()); v = v shr 5 }; append((v + 63).toChar()) }
        }
        return p.joinToString("") { q ->
            val a = Math.round(q.lat * 1e6).toInt()
            val b = Math.round(q.lon * 1e6).toInt()
            (zahl(a - lat) + zahl(b - lon)).also { lat = a; lon = b }
        }
    }

    private fun netz(vararg wege: Triple<String, String?, List<Punkt>>) = netzLesen(
        JSONObject().put("result", JSONArray(wege.map { (h, n, p) ->
            JSONObject().put("h", h).put("n", n ?: JSONObject.NULL).put("f", JSONObject.NULL).put("a", JSONObject.NULL).put("g", linie(*p.toTypedArray()))
        })).toString(), M, 0,
    )

    private val M = Punkt(52.51, 13.455)
    /** Meter nach Norden und Osten von der Mitte. */
    private fun m(nord: Int, ost: Int) = Punkt(M.lat + nord / 111_195.0, M.lon + ost / (111_195.0 * Math.cos(Math.toRadians(M.lat))))

    @Test fun fuehrungZeigtNurDenNaechstenSchritt() {
        // 300 m nach Norden, links in die Querstraße, nach 200 m rechts in einen Weg ohne Namen.
        val n = netz(
            Triple("residential", "Lange Straße", listOf(m(0, 0), m(300, 0), m(600, 0))),
            Triple("residential", "Querstraße", listOf(m(300, 0), m(300, -200), m(300, -500))),
            Triple("footway", null, listOf(m(300, -200), m(400, -200))),
            // Nicht verbunden: Darüber darf nie ein Weg führen, auch wenn er näher am Ziel liegt.
            Triple("footway", "Hinterhof", listOf(m(405, -205), m(405, -190))),
        )
        val r = n.route(m(0, 3), m(402, -200))!!
        assertEquals(600.0, r.laenge, 3.0)
        val s = r.schritt(m(0, 3), 0.0)
        assertEquals("300 m Links abbiegen Querstraße", "${s.meterText()} ${s.titel()} ${s.strasse}")
        assertEquals(0.0, drehung(0.0, s.blick), 10.0)
        assertEquals("Jetzt", r.schritt(m(290, 0), 280.0).meterText())
        val zwei = r.schritt(m(300, -10), 300.0)
        assertEquals("190 m Rechts abbiegen null", "${zwei.meterText()} ${zwei.titel()} ${zwei.strasse}")
        assertEquals(270.0, zwei.blick, 5.0)
        val drei = r.schritt(m(310, -200), 505.0)
        assertEquals("90 m Zum Ziel", "${drei.meterText()} ${drei.titel()}")
        assertNull(drei.winkel)
        // Falsch weitergelaufen: Der Abstand löst eine neue Route aus, von dort geht es zurück.
        assertTrue(r.schritt(m(400, 0), 300.0).abstand > 90)
        assertEquals("100 m Rechts abbiegen", n.route(m(400, 0), m(402, -200))!!.schritt(m(400, 0), 0.0).let { "${it.meterText()} ${it.titel()}" })
        // Außerhalb des geladenen Bereichs gibt es nur die Luftlinie.
        assertNull(n.route(m(0, 0), Punkt(52.56, 13.455)))
    }

    @Test fun strassenseiteWechselnIstKeinAbbiegen() {
        // Der Gehweg wechselt nach 100 m die Straßenseite, erst nach 250 m geht es rechts ab.
        val n = netz(
            Triple("footway", null, listOf(m(0, 8), m(100, 8), m(100, -8), m(250, -8), m(250, 200))),
            Triple("secondary", "Hauptstraße", listOf(m(-50, 0), m(0, 0), m(255, 0), m(400, 0))),
            Triple("footway", null, listOf(m(0, 0), m(0, 8))),
            Triple("residential", "Nebenstraße", listOf(m(255, 0), m(255, 300))),
        )
        val s = n.route(m(0, 8), m(250, 200))!!.schritt(m(0, 8), 0.0)
        assertEquals("270 m Rechts abbiegen Nebenstraße", "${s.meterText()} ${s.titel()} ${s.strasse}")
    }

    @Test fun abbiegenInWorten() {
        fun t(w: Double?) = Schritt(80.0, w, null, 0.0, 80.0, 0.0, 0.0).titel()
        assertEquals(
            listOf("Links abbiegen", "Halb rechts abbiegen", "Scharf links abbiegen", "Umkehren", "Zum Ziel"),
            listOf(-90.0, 45.0, -140.0, 175.0, null).map(::t),
        )
    }

    @Test fun wegeabfrageVerraetNurDenGerundetenPunkt() {
        val a = Ortsdaten.wegeabfrage(gerundet(Punkt(52.5108, 13.4597)))
        assertEquals(a, Ortsdaten.wegeabfrage(gerundet(Punkt(52.5191, 13.4551))))
        assertFalse(a.contains("52.5108") || a.contains("13.4597"))
    }

    @Test fun gedenkenOhneKneipentipps() {
        val abend = zeit("2027-01-13T21:00")
        for (o in boxi.stationen) {
            val bar = ort("bar", Kategorie.BAR, o.punkt.lat + 0.001, o.punkt.lon, "24/7")
            val tipps = empfehlungen(o, listOf(bar), Tour(listOf(o), emptySet()), abend)
            assertEquals(o.id, if (o.kiez!!.ruhig) 1 else 2, tipps.size)
            assertEquals(o.kiez!!.tipp, tipps[0])
        }
    }

    @Test fun biergartenNurImSommerSicher() {
        val b = ort("b", Kategorie.BAR, 52.5, 13.4, "Mo-Su 12:00-22:00").copy(nurSommer = true)
        assertEquals(Status.UNBEKANNT, b.status(zeit("2026-12-24T14:00")))
        assertEquals(Status.OFFEN, b.status(zeit("2027-07-14T14:00")))
    }

    @Test fun recherchierteEisbahnen() {
        val bahnen = eisbahnenLesen(File("src/main/assets/eisbahnen.json").readText()).associateBy { it.id }
        assertEquals(bahnen.size, 20)
        fun st(id: String, s: String) = bahnen.getValue("eis/$id").status(zeit(s))
        assertEquals(Status.ZU, st("neukoelln", "2026-12-24T12:00"))
        assertEquals(Status.OFFEN, st("lankwitz", "2026-12-24T12:30"))
        assertEquals(Status.OFFEN, st("gruenau", "2026-12-25T11:00"))
        assertEquals(Status.UNBEKANNT, st("neptunbrunnen", "2026-12-25T12:30"))
        assertEquals(Status.ZU, st("neukoelln", "2027-04-10T10:00"))
        assertEquals(Status.UNBEKANNT, st("neukoelln", "2027-12-10T10:00"))
        assertEquals(Status.UNBEKANNT, st("horst-dohm", "2027-03-05T10:00"))
        assertEquals(Status.UNBEKANNT, st("babelsberg", "2026-12-28T13:00"))
        assertEquals("Saison ab 11.1.2027", bahnen.getValue("eis/mall-of-berlin").heuteText(LocalDate.of(2026, 12, 24)))
        assertEquals("Saison beendet", bahnen.getValue("eis/neukoelln").heuteText(LocalDate.of(2027, 4, 10)))
        for (b in bahnen.values) {
            assertTrue(b.id, b.punkt.lat in 52.3..52.7 && b.punkt.lon in 13.0..13.8)
            assertTrue(b.saison!!.quelle.startsWith("https://"))
            // Jede eingetragene Zeit muss lesbar sein, sonst fiele ein Tippfehler nur als "unbekannt" auf.
            for (z in b.saison!!.sonder.values.filter { it.isNotEmpty() } + listOfNotNull(b.zeiten?.ifEmpty { null })) {
                assertTrue("${b.id}: $z", Oeffnungszeiten.lesen(z).spannen(LocalDate.of(2026, 11, 18)) != null)
            }
        }
    }

    @Test fun osmAntwort() {
        fun f(id: Int, felder: String, lage: String = """{"type":"Point","coordinates":[13.4,52.5]}""") =
            """{"type":"Feature","geometry":$lage,"properties":{"osm_type":"N","osm_id":$id,"access":null,$felder}}"""
        val orte = osmLesen(
            """{"features":[""" + listOf(
                f(1, """"amenity":"bar","name":"A","website":"javascript:x""""),
                f(2, """"leisure":"ice_rink","name":"Eis""""),
                f(3, """"amenity":"bar","name":null"""),
                f(4, """"shop":"kiosk","name":null"""),
                f(5, """"leisure":"park","name":"P"""", "null"),
            ).joinToString() + "]}",
        )
        assertEquals(listOf("N1", "N2", "N4"), orte.map { it.id })
        assertEquals(Punkt(52.5, 13.4), orte[0].punkt)
        assertNull(orte[0].link)
        val bahn = Ort("eis/x", "x", Kategorie.EIS, Punkt(52.501, 13.4))
        assertEquals(listOf("eis/x", "N1", "N4"), zusammenfuehren(orte, listOf(bahn)).map { it.id })
    }

    @Test fun schilderNachJahreszeit() {
        assertTrue(Schild.EIS in schilder(12) && Schild.BADEN !in schilder(12))
        assertTrue(Schild.EIS !in schilder(7) && Schild.BADEN in schilder(7))
        for (k in Kategorie.entries) k.schild
    }

    private fun j(s: String) = org.json.JSONObject(s)

    @Test fun kulturdaten() {
        fun termin(a: String, tag: String, von: String, bis: String, status: String = "event.scheduled") = j(
            """{"schedule":{"startDate":"$tag","endDate":"$tag","startTime":"$von","endTime":"$bis"},"scheduleStatus":"$status",
            "attractions":[{"referenceId":"$a"}],"locations":[{"referenceId":"L"}]}""",
        )
        fun angebot(id: String, vararg tags: String) = j(
            """{"identifier":"$id","title":{"de":"Konzert ........ $id"},"website":"www.x.de","tags":[${tags.joinToString { "\"attraction.category.$it\"" }}]}""",
        )
        val staette = j("""{"identifier":"L","title":{"de":"Saal "},"address":{"streetAddress":"Weg 1","postalCode":"10115"}}""")
        val orte = kulturdatenLesen(
            listOf(
                termin("M", "2026-12-28", "19:00:00", "21:30:00"), termin("M", "2026-12-27", "18:00:00", "00:00:00"),
                termin("K", "2026-12-28", "10:00:00", "11:00:00"), termin("B", "2026-12-28", "10:00:00", "11:00:00"),
                termin("X", "2026-12-28", "10:00:00", "11:00:00", "event.cancelled"),
            ),
            listOf(angebot("M", "Music"), angebot("K", "Music", "Children"), angebot("B", "Politics"), angebot("X", "Music")),
            listOf(staette),
        )
        val m = orte.single()
        assertEquals("Weg 1, 10115 Berlin", m.adresse)
        assertEquals("Konzert M", m.ort.name)
        assertEquals("https://www.x.de", m.ort.link)
        fun pruefe(s: String, status: Status, text: String) {
            assertEquals(s, status, m.ort.status(zeit(s)))
            assertEquals(text, terminText(m.ort, zeit(s)))
        }
        pruefe("2026-12-25T12:00", Status.UNBEKANNT, "am 27.12. um 18 Uhr")
        pruefe("2026-12-26T12:00", Status.UNBEKANNT, "morgen um 18 Uhr")
        pruefe("2026-12-27T12:00", Status.OFFEN, "beginnt um 18 Uhr")
        pruefe("2026-12-27T19:00", Status.OFFEN, "seit 18 Uhr")
        pruefe("2026-12-28T20:00", Status.OFFEN, "läuft bis 21:30 Uhr")
        pruefe("2026-12-28T22:00", Status.ZU, "vorbei")
        assertEquals(m.ort, ortLesen(j(ortSchreiben(m.ort).toString())))
    }

    @Test fun festeMitMehrerenWochenenden() {
        val json = """{"index":[
            {"id":1,"name":"Markt","strasse":"Platz","plz_ort":"10178","von":"19.12.2026\n26.12.2026","bis":"20.12.2026\n27.12.2026","oeffnungszeiten":"12-20 Uhr"},
            {"id":2,"bezeichnung":"Dauerlauf","strasse":"Platz","plz":"1","von":"08.05.2026","bis":"10.05.2029"},
            {"id":3,"name":"Ohne Datum","strasse":"Platz","plz_ort":"1","von":"","bis":""}]}"""
        val o = festeLesen(json, "wm", LocalDate.of(2026, 12, 24)).single().ort
        assertEquals("wm/1", o.id)
        assertEquals(2, o.termine.size)
        assertEquals("heute, Uhrzeit unbekannt", terminText(o, zeit("2026-12-26T21:00")))
        assertEquals("morgen", terminText(o, zeit("2026-12-26T22:30")))
        assertEquals(Status.UNBEKANNT, o.status(zeit("2026-12-26T22:30")))
        assertEquals(Status.ZU, o.status(zeit("2026-12-27T22:30")))
    }

    @Test fun veranstaltungenErstNachTagDannNachWeg() {
        fun t(id: String, lat: Double, tag: String) = ort(id, Kategorie.TERMIN, lat, 13.405)
            .copy(termine = listOf(Termin(zeit("${tag}T18:00"), zeit("${tag}T20:00"))))
        val orte = listOf(t("morgen-nah", 52.521, "2026-12-26"), t("heute-weit", 52.6, "2026-12-25"), t("vorbei", 52.52, "2026-12-24"))
        val jetzt = zeit("2026-12-25T12:00")
        assertEquals(listOf("heute-weit", "morgen-nah"), filtern(orte, mitte, Filter(Schild.HEUTE), jetzt).map { it.ort.id })
        assertEquals(listOf("heute-weit"), filtern(orte, mitte, Filter(), jetzt).map { it.ort.id })
        assertEquals(listOf("vorbei"), filtern(orte, mitte, Filter(Schild.GEMERKT), jetzt, setOf("vorbei")).map { it.ort.id })
    }

    @Test fun gluecksradZeigtNurPassendes() {
        val orte = listOf(
            ort("bar", Kategorie.BAR, 52.521, 13.405, "24/7"),
            ort("zu", Kategorie.IMBISS, 52.521, 13.405, "Mo-Su off"),
            ort("bahn", Kategorie.EIS, 52.521, 13.405, "24/7"),
            ort(OHNE_NAMEN, Kategorie.SPAETI, 52.521, 13.405, "24/7"),
        )
        fun felder(s: String, gemerkt: Set<String> = emptySet()) = radfelder(orte, gemerkt, mitte, zeit(s)).map { it.schild }
        assertEquals(listOf(Schild.BAR), felder("2027-01-13T23:00"))
        assertEquals(listOf(Schild.EIS, Schild.BAR), felder("2027-01-13T19:00"))
        assertEquals(listOf(Schild.BAR), felder("2027-07-14T19:00"))
        // Gemerktes muss auch zur Uhrzeit passen, offen und erreichbar sein.
        assertEquals(listOf(Schild.BAR), felder("2027-01-13T23:00", setOf("bahn", "zu")))
        assertEquals(listOf(Schild.BAR, Schild.GEMERKT), felder("2027-01-13T23:00", setOf("bar")))
        val paris = ort("paris", Kategorie.BAR, 48.86, 2.35, "24/7")
        assertTrue(radfelder(listOf(paris), setOf("paris"), mitte, zeit("2027-01-13T23:00")).isEmpty())
        val eins = radfelder(orte, emptySet(), mitte, zeit("2027-01-13T19:00"))
        assertEquals(6, radFuellen(eins).size)
        assertTrue(radFuellen(emptyList()).isEmpty())
        // Selbst gewählte Arten gehen auch mittags, nur Geschlossenes und Namenloses bleibt draußen.
        assertEquals(listOf(Schild.BAR, Schild.EIS), artenJetzt(orte, emptySet(), mitte, zeit("2027-01-13T12:00")).map { it.schild })
    }

    @Test fun nichtsVorschlagenWasZuHat() {
        val cafe = ort("cafe", Kategorie.CAFE, 52.521, 13.405, "Mo-Su 09:00-18:00")
        val spaetes = ort("spaetes", Kategorie.CAFE, 52.55, 13.405, "Mo-Su 09:00-23:00")
        val unbekannt = ort("unbekannt", Kategorie.CAFE, 52.5201, 13.405)
        fun arten(s: String, vararg o: Ort) = artenJetzt(o.toList(), emptySet(), mitte, zeit(s)).flatMap { f -> f.orte.map { it.ort.id } }
        assertEquals(listOf("cafe"), arten("2027-01-13T15:00", cafe, unbekannt))
        assertEquals(listOf("unbekannt"), arten("2027-01-13T15:00", unbekannt))
        // Abends verschwindet "Café", außer ein Café hat wirklich noch offen.
        assertTrue(arten("2027-01-13T20:00", cafe, unbekannt).isEmpty())
        assertEquals(listOf("spaetes"), arten("2027-01-13T20:00", cafe, unbekannt, spaetes))
        // Mehr als 5 km weg zählt nur, wenn nichts Näheres offen hat.
        assertEquals(listOf("spaetes"), arten("2027-01-13T20:00", cafe, spaetes.copy(punkt = Punkt(52.57, 13.405))))
        // Ein Park ohne Zeiten gilt als offen.
        assertTrue(ort("park", Kategorie.NATUR, 52.52, 13.4).sicherOffen(zeit("2027-01-13T15:00")))

        fun termin(vararg t: Termin) = ort("t", Kategorie.TERMIN, 52.521, 13.405).copy(termine = t.toList())
        val stueck = Termin(zeit("2027-01-13T17:00"), zeit("2027-01-13T19:00"))
        val spaeter = Termin(zeit("2027-01-13T20:00"), zeit("2027-01-13T23:00"), endeBekannt = false)
        val schau = Termin(zeit("2027-01-13T10:00"), zeit("2027-01-13T18:00"))
        assertTrue(termin(stueck).lohntJetzt(zeit("2027-01-13T16:59")))
        assertFalse(termin(stueck).lohntJetzt(zeit("2027-01-13T17:00")))
        assertFalse(termin(spaeter).lohntJetzt(zeit("2027-01-13T20:30")))
        assertTrue(termin(schau).lohntJetzt(zeit("2027-01-13T17:30")))
        assertFalse(termin(schau).lohntJetzt(zeit("2027-01-13T18:00")))
        assertEquals("beginnt um 20 Uhr", terminText(termin(stueck, spaeter), zeit("2027-01-13T17:30")))
        // Läuft das Stück schon, zeigt es nur noch die Karte.
        assertEquals(1, filtern(listOf(termin(stueck)), mitte, Filter(), zeit("2027-01-13T17:30")).size)
        assertTrue(passtJetzt(listOf(termin(stueck)), mitte, zeit("2027-01-13T17:30")).isEmpty())
    }

    @Test fun startseiteHatFastImmerEinenVorschlag() {
        val nacht = zeit("2027-01-13T04:30") // Nur der Späti passt.
        val bar = ort("bar", Kategorie.BAR, 52.53, 13.405, "24/7")
        val naeher = ort("naeher", Kategorie.CAFE, 52.525, 13.405, "24/7")
        val unbekannt = ort("unbekannt", Kategorie.BAR, 52.5201, 13.405)
        val spaeti = ort("spaeti", Kategorie.SPAETI, 52.54, 13.405, "24/7")
        fun tipp(vararg o: Ort) = passtJetzt(o.toList(), mitte, nacht).firstOrNull()?.let { (idee, ort) -> idee?.titel to ort.id }
        assertEquals("Schnell zum Späti" to "spaeti", tipp(bar, naeher, spaeti))
        assertEquals(null to "naeher", tipp(bar, naeher, unbekannt))
        assertNull(tipp(unbekannt))
    }

    @Test fun fremdeOrteNurBeiKulturUndAktivitaeten() {
        val fremd = listOf(Kategorie.BAR, Kategorie.CAFE, Kategorie.RESTAURANT, Kategorie.IMBISS, Kategorie.SPAETI, Kategorie.NATUR).map { ort("fremd$it", it, 52.521, 13.405, "24/7") }
        val frei = listOf(Kategorie.KULTUR, Kategorie.SPASS, Kategorie.EIS).map { ort("$it", it, 52.521, 13.405, "24/7") }
        val meins = ort("fremdBAR", Kategorie.BAR, 52.521, 13.405).copy(name = "Meine Bar", notiz = "gut")
        val weit = ort("weit", Kategorie.CAFE, 52.62, 13.405, "24/7")
        assertEquals(frei, sichtbar(fremd + frei, emptyList()))
        // Eigenes behält Name und Notiz und bekommt frische Zeiten.
        val da = sichtbar(fremd + frei, listOf(meins, weit))
        assertEquals(listOf(meins.copy(zeiten = "24/7"), weit) + frei, da)
        val jetzt = zeit("2027-01-13T14:00")
        assertEquals(listOf(Schild.BAR, Schild.CAFE, Schild.EIS, Schild.KULTUR, Schild.SPASS), artenJetzt(da, setOf("fremdBAR", "weit"), mitte, jetzt).map { it.schild })
        // Das Café ist 11 km weg und zählt nur, solange es kein nahes gibt.
        assertTrue("weit" in filtern(da, mitte, Filter(Schild.CAFE), jetzt).map { it.ort.id })
        assertTrue(passtJetzt(da, mitte, jetzt).any { it.second.id == "weit" })
        fun amRad(o: List<Ort>) = (radfelder(o, setOf("weit"), mitte, jetzt) + artenJetzt(o, setOf("weit"), mitte, jetzt)).filter { it.schild == Schild.CAFE }
        assertEquals(listOf(listOf("weit"), listOf("weit")), amRad(da).map { f -> f.orte.map { it.ort.id } })
        assertTrue(amRad(da + ort("nah", Kategorie.CAFE, 52.521, 13.405, "24/7")).all { f -> f.orte.map { it.ort.id } == listOf("nah") })
        // „Alle“ bleibt bei der einzigen Art, wenn es nur eine gibt.
        val arten = artenJetzt(da, emptySet(), mitte, jetzt)
        assertEquals(arten[0].schild, andereArt(arten.take(1), listOf(arten[0].schild)))
        assertNull(andereArt(emptyList(), listOf(Schild.BAR)))
    }

    @Test fun naturNurAusEigenenOrten() {
        val fremderPark = ort("fremderPark", Kategorie.NATUR, 52.521, 13.405)
        val meinPark = ort("meinPark", Kategorie.NATUR, 52.522, 13.405)
        val museum = ort("museum", Kategorie.KULTUR, 52.523, 13.405, "Mo-Su 10:00-18:00")
        val tags = zeit("2027-01-13T14:00")
        val nachts = zeit("2027-01-13T22:00")
        fun a(eigene: List<Ort>, jetzt: LocalDateTime, u: Umkreis = Umkreis()) =
            rechnen(Bestand(listOf(fremderPark, museum), eigene + museum, listOf(fremderPark.copy(id = "parkStadt")), u), ring, mitte, Filter(), Zielwahl(), jetzt)
        fun Ansicht.alle() = (treffer + aufDemWeg + listOfNotNull(ziel) + (rad + arten + artenJetzt).flatMap { it.orte }).map { it.ort.id }.toSet()

        // Ohne eigenen Naturort: weder Park noch Art, auch nicht aus den Orten der ganzen Stadt. Das Museum bleibt.
        for (u in listOf(Umkreis(), Umkreis(10), Umkreis(ring = true))) a(emptyList(), tags, u).let {
            assertEquals(setOf("museum"), it.alle())
            assertFalse(Schild.NATUR in it.leiste || Schild.NATUR in it.tourArten)
        }
        // Mit eigenem: Er steht auf der Karte und in der Leiste, bleibt aber vom Rad weg.
        val mit = a(listOf(meinPark), tags)
        assertEquals(setOf("museum", "meinPark"), mit.alle())
        assertTrue(Schild.NATUR in mit.leiste && Schild.NATUR in mit.tourArten)
        assertEquals("immer offen", statusText(meinPark, nachts))
        assertFalse("meinPark" in mit.rad.filter { it.schild != Schild.GEMERKT }.flatMap { it.orte }.map { it.ort.id })
        // Bei Dunkelheit passt er nicht mehr, auf der Karte bleibt er.
        val dunkel = a(listOf(meinPark), nachts)
        assertTrue("meinPark" in dunkel.treffer.map { it.ort.id } && dunkel.artenJetzt.none { it.schild == Schild.NATUR })
        // Einen gespeicherten fremden Park sieht man auch, und beim Eintragen steht Natur zur Wahl.
        assertTrue("fremderPark" in a(listOf(fremderPark), tags).alle())
        assertTrue(Kategorie.NATUR in WAEHLBAR)
    }

    @Test fun nachtsBleibenAlleArten() {
        val nachts = zeit("2027-01-13T00:20")
        fun da(id: String, k: Kategorie, zeiten: String?) = ort(id, k, 52.521, 13.405, zeiten)
        val orte = listOf(
            da("bahn", Kategorie.EIS, "Mo-Su 10:00-21:00"), da("kegeln", Kategorie.SPASS, "Th-Su 14:00-23:00"), da("museum", Kategorie.KULTUR, null),
            da("park", Kategorie.NATUR, null), da("bar", Kategorie.BAR, "Mo-Su 18:00-02:00"), da("barZu", Kategorie.BAR, "Mo-Su 18:00-23:00"),
        )
        val arten = alleArten(orte, setOf("bar"), mitte, nachts)
        assertEquals(setOf(Schild.EIS, Schild.SPASS, Schild.KULTUR, Schild.NATUR, Schild.BAR, Schild.GEMERKT), arten.map { it.schild }.toSet())
        assertEquals(listOf("bar"), arten.first { it.schild == Schild.BAR }.orte.map { it.ort.id })
        // „Alle“ zeigt auch nachts jede Art einmal, bevor sich eine wiederholt. „Erkundet“ ist keine Art.
        for (saat in 1..20) {
            val zufall = kotlin.random.Random(saat)
            val runde = (1..5).fold(emptyList<Schild>()) { bisher, _ -> bisher + andereArt(arten, bisher, zufall)!! }
            assertEquals(arten.map { it.schild }.toSet() - Schild.GEMERKT, runde.toSet())
            assertTrue(andereArt(arten, runde, zufall) != runde.last())
        }
        // Gelost und vorgeschlagen wird weiter nur Offenes.
        assertEquals(listOf(Schild.BAR), artenJetzt(orte, emptySet(), mitte, nachts).map { it.schild })
        assertTrue(passtJetzt(orte, mitte, nachts).all { it.second.lohntJetzt(nachts) })
        assertEquals("öffnet heute um 10 Uhr", orte[0].oeffnet(nachts))
        assertEquals("öffnet morgen um 10 Uhr", orte[0].oeffnet(zeit("2027-01-13T22:00")))
        assertEquals("öffnet morgen um 14 Uhr", orte[1].oeffnet(nachts))
        assertEquals("öffnet Donnerstag um 14 Uhr", orte[1].oeffnet(zeit("2027-01-11T12:00")))
        assertNull(orte[2].oeffnet(nachts))
        assertNull(orte[4].oeffnet(nachts))
        assertNull(da("nie", Kategorie.BAR, "Mo-Su off").oeffnet(nachts))
    }

    @Test fun offenBisZeigtDasEnde() {
        fun bis(z: String?, t: String, k: Kategorie = Kategorie.BAR) = ort("o", k, 52.521, 13.405, z).offenBis(zeit(t))
        assertEquals("offen bis 23 Uhr", bis("Mo-Su 17:00-23:00", "2027-01-13T20:00"))
        assertEquals("offen bis 2 Uhr", bis("Mo-Su 18:00-02:00", "2027-01-13T20:00"))
        assertEquals("offen bis 2 Uhr", bis("Mo-Su 18:00-02:00", "2027-01-14T01:00"))
        assertEquals("offen bis 24 Uhr", bis("Mo-Su 18:00-24:00", "2027-01-13T20:00"))
        assertEquals("offen bis 22:30 Uhr oder länger", bis("Mo-Su 18:00-22:30+", "2027-01-13T20:00"))
        // Kein festes Ende, geschlossen oder unbekannt.
        assertNull(bis("Mo-Su 00:00-24:00", "2027-01-13T20:00"))
        assertNull(bis("24/7", "2027-01-13T20:00"))
        assertNull(bis("Mo-Su 18:00-02:00", "2027-01-13T10:00"))
        assertNull(bis(null, "2027-01-13T20:00"))
        assertNull(bis(null, "2027-01-13T20:00", Kategorie.NATUR))
    }

    @Test fun gewaehlteArtLaesstAndereAlsPunkte() {
        val bar = ort("bar", Kategorie.BAR, 52.521, 13.405, "Mo-Su 18:00-02:00")
        val kneipe = ort("kneipe", Kategorie.BAR, 52.522, 13.405, "Mo-Su 18:00-02:00")
        val museum = ort("museum", Kategorie.KULTUR, 52.523, 13.405, "Mo-Su 10:00-22:00")
        fun a(eigene: List<Ort>, f: Filter) = rechnen(Bestand(listOf(museum, museum.copy(id = "fremd")), eigene, emptyList(), Umkreis()), ring, mitte, f, Zielwahl(), zeit("2027-01-13T20:00"))
        val alle = a(listOf(bar, kneipe, museum), Filter())
        assertTrue(alle.andere.isEmpty() && alle.nochEiner)
        val bars = a(listOf(bar, kneipe, museum), Filter(Schild.BAR))
        assertEquals(setOf("bar", "kneipe"), bars.treffer.map { it.ort.id }.toSet())
        assertEquals(listOf("museum"), bars.andere.map { it.ort.id })
        assertTrue(bars.nochEiner)
        // Nur ein Ort dieser Art: keine „Andere Bar“.
        assertFalse(a(listOf(bar), Filter(Schild.BAR)).nochEiner)
        assertFalse(a(emptyList(), Filter()).nochEiner)
    }

    @Test fun wischenFuehrtNurZuOffenem() {
        val nachts = zeit("2027-01-13T00:20")
        val abends = zeit("2027-01-13T20:00")
        fun bar(id: String, zeiten: String) = ort(id, Kategorie.BAR, 52.521, 13.405, zeiten)
        val frei = listOf(
            ort("bahn", Kategorie.EIS, 52.522, 13.405, "Mo-Su 10:00-21:00"), ort("kegeln", Kategorie.SPASS, 52.523, 13.405, "Mo-Su 14:00-23:00"),
            ort("museum", Kategorie.KULTUR, 52.524, 13.405, "Mo-Su 10:00-18:00"),
        )
        val bars = listOf(bar("a", "Mo-Su 18:00-02:00"), bar("b", "Mo-Su 18:00-02:00"), bar("zu", "Mo-Su 18:00-23:00"))
        fun a(eigene: List<Ort>, wann: LocalDateTime, w: Zielwahl = Zielwahl(), art: Schild = Schild.JETZT) =
            rechnen(Bestand(frei, eigene + frei, emptyList(), Umkreis()), ring, mitte, Filter(art), w, wann)

        // Jeder Wisch bringt einen anderen Ort, der sich lohnt, auch wenn „Alle“ gerade Geschlossenes zeigt.
        for (saat in 1..20) for (wann in listOf(nachts, abends)) for (start in listOf(Zielwahl(), Zielwahl(gezeigt = listOf(Schild.EIS)), Zielwahl(gezeigt = listOf(Schild.BAR, Schild.KULTUR)))) {
            val zufall = kotlin.random.Random(saat)
            var w = start
            var vorher = a(bars, wann, w)
            assertTrue(vorher.nochEiner)
            repeat(15) {
                w = andereWahl(vorher, w, zufall)
                val neu = a(bars, wann, w)
                assertTrue(neu.ziel!!.ort.lohntJetzt(wann))
                assertTrue(neu.ziel!!.ort.id != vorher.ziel!!.ort.id)
                vorher = neu
            }
        }
        // Nur ein Ort offen: Dort ist Schluss, von einem geschlossenen aus führt der Wisch hin.
        val einer = a(bars.take(1), nachts)
        assertEquals("a", einer.ziel?.ort?.id)
        assertFalse(einer.nochEiner)
        assertEquals(Zielwahl(), andereWahl(einer, Zielwahl()))
        val zuerstZu = Zielwahl(gezeigt = listOf(Schild.BAR, Schild.EIS))
        assertEquals("a", a(bars.take(1), nachts, andereWahl(a(bars.take(1), nachts, zuerstZu), zuerstZu)).ziel?.ort?.id)
        // Nichts offen: Der Vorschlag bleibt stehen.
        val allesZu = a(emptyList(), nachts, Zielwahl(gezeigt = listOf(Schild.EIS)))
        assertEquals("bahn", allesZu.ziel?.ort?.id)
        assertFalse(allesZu.nochEiner)
        // Gewählte Art: offen wechselt durch, ganz geschlossen bleibt stehen.
        val zweiZu = listOf(bar("x", "Mo-Su 18:00-23:00"), bar("y", "Mo-Su 18:00-23:00"))
        assertTrue(a(bars, nachts, art = Schild.BAR).nochEiner)
        assertFalse(a(zweiZu, nachts, art = Schild.BAR).nochEiner)
        // Der Tipp auf „Alle“ geht weiter durch alle Arten, auch geschlossene.
        assertTrue(a(bars, nachts).arten.map { it.schild }.containsAll(listOf(Schild.EIS, Schild.SPASS, Schild.KULTUR, Schild.BAR)))
    }

    private val ring = ringLesen(File("src/main/assets/ringbahn.txt").readText())

    @Test fun ringTrenntInnenUndAussen() {
        fun drin(lat: Double, lon: Double) = Umkreis(ring = true).enthaelt(Punkt(lat, lon), mitte, ring)
        // Knapp innerhalb und knapp außerhalb: beide Seiten der Bahnhöfe Ostkreuz und Westkreuz.
        assertTrue(drin(52.5030, 13.4660))
        assertFalse(drin(52.5030, 13.4720))
        assertTrue(drin(52.5012, 13.2870))
        assertFalse(drin(52.5012, 13.2790))
        // Tempelhofer Feld liegt drin, Treptower Park und Olympiastadion nicht.
        assertTrue(drin(52.4730, 13.4030))
        assertFalse(drin(52.4862, 13.4717))
        assertFalse(drin(52.5147, 13.2395))
    }

    @Test fun flaecheEndetAmRing() {
        val alex = Punkt(52.5219, 13.4132)
        assertTrue(flaeche(Umkreis(), alex, ring).isEmpty())
        assertEquals(ring, flaeche(Umkreis(ring = true), alex, ring))
        flaeche(Umkreis(5), alex, ring).forEach { assertEquals(5000.0, entfernung(alex, it), 25.0) }
        // 1 km um den Alexanderplatz berührt den Ring nicht, 5 km schon.
        assertEquals(1000.0, flaeche(Umkreis(1, true), alex, ring).maxOf { entfernung(alex, it) }, 5.0)
        val rest = flaeche(Umkreis(5, true), alex, ring)
        assertTrue(rest.all { entfernung(alex, it) < 5005 })
        // Der Ring ist im Nordosten näher als 5 km: Dort liegt der Rand auf der Ringlinie.
        assertTrue(rest.any { it in ring })
        // Olympiastadion: 1 km reicht nicht hinein, 5 km schon.
        val stadion = Punkt(52.5147, 13.2395)
        assertTrue(flaeche(Umkreis(1, true), stadion, ring).isEmpty())
        assertTrue(flaeche(Umkreis(5, true), stadion, ring).isNotEmpty())
        // Treptower Park liegt in einer Einbuchtung des Rings.
        val treptow = Punkt(52.4862, 13.4717)
        assertTrue(flaeche(Umkreis(5, true), treptow, ring).isNotEmpty())
        assertEquals(listOf("", "5 km", "5 km, Ring", "Ganzer Ring"), listOf(Umkreis(), Umkreis(5), Umkreis(5, true), Umkreis(ring = true)).map { it.text })
    }

    @Test fun fremdesNurInDerAngetipptenArt() {
        val jetzt = zeit("2027-01-13T14:00")
        val bar = ort("bar", Kategorie.BAR, 52.521, 13.405, "24/7")
        val meinMuseum = ort("meinMuseum", Kategorie.KULTUR, 52.522, 13.405, "24/7")
        val fremd = listOf(Kategorie.KULTUR, Kategorie.SPASS, Kategorie.EIS).map { ort("fremd$it", it, 52.5205, 13.405, "24/7") } +
            ort("fremdTERMIN", Kategorie.TERMIN, 52.5205, 13.405).copy(termine = listOf(Termin(jetzt.minusHours(1), jetzt.plusHours(8))))
        fun a(art: Schild, w: Zielwahl = Zielwahl(), eigene: List<Ort> = listOf(bar, meinMuseum)) = rechnen(Bestand(fremd, eigene, emptyList(), Umkreis()), ring, mitte, Filter(art), w, jetzt)
        fun List<Treffer>.ids() = map { it.ort.id }.toSet()

        for (art in listOf(Schild.JETZT, Schild.GEMERKT)) a(art).let { x ->
            assertEquals(setOf("bar", "meinMuseum"), x.treffer.ids())
            assertTrue(x.andere.isEmpty())
            val sonst = x.aufDemWeg + listOfNotNull(x.ziel) + x.feld?.orte.orEmpty() + (x.rad + x.arten + x.artenJetzt).flatMap { it.orte }
            assertEquals(setOf("bar", "meinMuseum"), sonst.ids())
        }
        // Angetippt kommt Fremdes dazu, die kleinen Punkte daneben bleiben eigene.
        val kultur = a(Schild.KULTUR)
        assertEquals(setOf("meinMuseum", "fremdKULTUR"), kultur.treffer.ids())
        assertEquals(setOf("bar"), kultur.andere.ids())
        assertTrue(kultur.nochEiner)
        val erster = kultur.ziel!!.ort.id
        assertEquals(setOf("meinMuseum", "fremdKULTUR") - erster, setOf(a(Schild.KULTUR, andereWahl(kultur, Zielwahl())).ziel!!.ort.id))
        // Die Knöpfe bleiben auch ohne eigenen Ort darin, am Rad stehen nur eigene Arten.
        val fremdeArten = listOf(Schild.HEUTE, Schild.EIS, Schild.KULTUR, Schild.SPASS)
        assertTrue(a(Schild.JETZT).leiste.containsAll(fremdeArten))
        assertEquals(setOf(Schild.BAR, Schild.KULTUR, Schild.GEMERKT), a(Schild.JETZT).eigeneArten.toSet())
        for (art in fremdeArten) assertTrue("fremd${art.kategorien[0]}" in a(art).treffer.ids() && a(art).ziel != null)
        // Ganz ohne eigene Orte lädt „Alle“ zum Eintragen ein, die Tour nimmt weiter auch Fremdes.
        a(Schild.JETZT, eigene = emptyList()).let { assertTrue(it.einladen && it.treffer.isEmpty() && it.ziel == null && Schild.KULTUR in it.tourArten) }
    }

    @Test fun ringBlendetNurAusUndStelltWiederHer() {
        val jetzt = zeit("2027-01-13T20:00")
        // Knapp außerhalb des Rings, eigene und fremde Orte auf beiden Seiten.
        val stadion = Punkt(52.5147, 13.2395)
        fun da(id: String, k: Kategorie, innen: Boolean, n: Int) = ort(id, k, (if (innen) 52.5060 else 52.5150) + n * 0.0005, if (innen) 13.3000 else 13.2450, "Mo-Su 10:00-23:00")
        val meine = listOf(true, false).flatMap { i -> listOf(Kategorie.BAR, Kategorie.RESTAURANT, Kategorie.KULTUR).flatMapIndexed { n, k -> listOf(da("$k-$i-1", k, i, n), da("$k-$i-2", k, i, n + 5)) } }
        val nah = listOf(da("kinoNah", Kategorie.KULTUR, false, 9))
        val stadt = listOf(da("kinoStadt", Kategorie.KULTUR, true, 9), ort("kinoFern", Kategorie.KULTUR, 52.5220, 13.4100, "Mo-Su 10:00-23:00"), meine[4].copy(zeiten = null))
        fun a(u: Umkreis, art: Schild, w: Zielwahl) = rechnen(Bestand(nah, meine, stadt, u), ring, stadion, Filter(art), w, jetzt)
        var geblieben = 0
        for (km in UMKREISE) for (art in listOf(Schild.JETZT, Schild.GEMERKT, Schild.BAR, Schild.KULTUR)) for (index in 0..4) for (gezeigt in listOf(emptyList(), listOf(Schild.KULTUR))) {
            val aus = Umkreis(km)
            val an = Umkreis(km, ring = true)
            val w = Zielwahl(index, gezeigt = gezeigt.takeIf { art == Schild.JETZT }.orEmpty())
            val vorher = a(aus, art, w)
            val wRing = umkreisWahl(vorher, w, an, ring)
            val imRing = a(an, art, wRing)
            // Ring an: nur weniger, und jeder Ort sieht genauso aus wie vorher.
            assertTrue(vorher.treffer.containsAll(imRing.treffer) && (vorher.treffer + vorher.andere).containsAll(imRing.andere))
            assertTrue(imRing.treffer.all { an.enthaelt(it.ort.punkt, stadion, ring) })
            assertEquals(vorher.leiste, imRing.leiste)
            // Der Vorschlag bleibt, solange er im Bereich liegt.
            if (vorher.ziel != null && an.enthaelt(vorher.ziel!!.ort.punkt, stadion, ring)) { assertEquals(vorher.ziel, imRing.ziel); geblieben++ }
            else imRing.ziel?.let { assertTrue(an.enthaelt(it.ort.punkt, stadion, ring)) }
            // Ring aus: genau der Stand von vorher, auch nach mehrmaligem Wechsel.
            assertEquals(w, umkreisWahl(imRing, wRing, aus, ring))
            assertEquals(vorher, a(aus, art, umkreisWahl(imRing, wRing, aus, ring)))
            // Im Ring gewischt: Dann bleibt der neue Ort auch ohne Ring, und der nächste Wisch bringt einen anderen.
            if (imRing.nochEiner) {
                val w2 = andereWahl(imRing, wRing, kotlin.random.Random(index))
                val gewischt = a(an, art, w2)
                assertTrue(gewischt.ziel!!.ort.id != imRing.ziel?.ort?.id)
                val w3 = umkreisWahl(gewischt, w2, aus, ring)
                val danach = a(aus, art, w3)
                assertEquals(gewischt.ziel, danach.ziel)
                assertTrue(a(aus, art, andereWahl(danach, w3, kotlin.random.Random(index))).ziel!!.ort.id != danach.ziel!!.ort.id)
            }
        }
        assertTrue(geblieben > 0)
    }

    @Test fun umkreisGiltFuerKarteAlleUndRad() {
        val abends = zeit("2027-01-13T20:00")
        val stadion = Punkt(52.5147, 13.2395)
        val orte = listOf(
            ort("barAussen", Kategorie.BAR, 52.5150, 13.2450, "Mo-Su 18:00-02:00"),
            ort("barRing", Kategorie.BAR, 52.5060, 13.3000, "Mo-Su 18:00-02:00"),
            ort("bahnAussen", Kategorie.EIS, 52.5160, 13.2400, "Mo-Su 10:00-22:00"),
        )
        val stadt = listOf(ort("kinoRing", Kategorie.KULTUR, 52.5050, 13.3300, "Mo-Su 10:00-23:00"))
        fun a(u: Umkreis, art: Schild = Schild.JETZT) = rechnen(Bestand(orte, orte + stadt, stadt, u), ring, stadion, Filter(art), Zielwahl(), abends)
        fun Ansicht.ids() = treffer.map { it.ort.id }.toSet()

        assertEquals(setOf("barAussen", "barRing", "bahnAussen", "kinoRing"), a(Umkreis()).ids())
        assertEquals(a(Umkreis()).arten.map { it.schild }, a(Umkreis()).leiste)

        val imRing = a(Umkreis(ring = true))
        assertEquals(setOf("barRing", "kinoRing"), imRing.ids())
        assertEquals(setOf("barRing", "kinoRing"), (imRing.rad + imRing.arten + imRing.artenJetzt).flatMap { it.orte }.map { it.ort.id }.toSet())
        // Eislaufen gibt es nur außerhalb: Es bleibt in der Leiste, aber ohne Vorschlag.
        assertTrue(Schild.EIS in imRing.leiste && imRing.arten.none { it.schild == Schild.EIS })
        assertNull(a(Umkreis(ring = true), Schild.EIS).ziel)

        assertEquals(setOf("barRing"), a(Umkreis(5, true)).ids())
        assertEquals(setOf("barAussen", "bahnAussen"), a(Umkreis(1)).ids())
        val fern = a(Umkreis(1, true))
        assertTrue(fern.ringFern && fern.ids().isEmpty() && fern.ziel == null && fern.rad.isEmpty())
        assertFalse(imRing.ringFern)
        // Die Tour bleibt unverändert.
        assertEquals(a(Umkreis()).tourArten, fern.tourArten)
        assertEquals(a(Umkreis()).tourArten, imRing.tourArten)
    }

    @Test fun saunenFehlen() {
        fun osm(art: String) = """{"features":[{"geometry":{"type":"Point","coordinates":[13.4,52.5]},"properties":{"osm_type":"N","osm_id":1,"name":"X","leisure":"$art"}}]}"""
        assertTrue(osmLesen(osm("sauna")).isEmpty())
        assertEquals(Kategorie.SPASS, osmLesen(osm("bowling_alley")).single().kategorie)
    }

    @Test fun parksHabenImmerOffen() {
        val nachts = zeit("2027-01-13T02:00")
        val park = ort("park", Kategorie.NATUR, 52.52, 13.4)
        val umzaeunt = ort("umzaeunt", Kategorie.NATUR, 52.52, 13.4, "Mo-Su 08:00-18:00")
        assertEquals("immer offen", statusText(park, nachts))
        assertEquals("immer offen", park.heuteText(nachts.toLocalDate()))
        // Eingetragene Zeiten gelten weiter, auch im Filter „Nur offene“.
        assertEquals(Status.ZU, umzaeunt.status(nachts))
        assertEquals(listOf("park"), filtern(listOf(park, umzaeunt), mitte, Filter(nurOffen = true), nachts).map { it.ort.id })
        assertEquals(Status.UNBEKANNT, ort("bad", Kategorie.BADEN, 52.52, 13.4).status(nachts))
    }

    @Test fun sicherungErgaenztNur() {
        val a = ort("a", Kategorie.BAR, 52.52, 13.405).copy(name = "Neu", notiz = "x")
        val b = ort("b", Kategorie.CAFE, 52.52, 13.405, "24/7")
        val alt = orteLesen(orteSchreiben(listOf(a.copy(name = "Alt"), b, b)))
        assertEquals(listOf(a, b), ergaenzen(listOf(a), alt))
        assertEquals(listOf(a), orteLesen(orteSchreiben(listOf(a))))
    }

    @Test fun orteSuchen() {
        val orte = listOf(
            ort("Zum Café Müller", Kategorie.CAFE, 52.521, 13.405), ort("Cafe Muller", Kategorie.CAFE, 52.55, 13.405),
            ort("Café Mü", Kategorie.CAFE, 52.53, 13.405), ort("Späti", Kategorie.SPAETI, 52.52, 13.405).copy(adresse = "Müllerstraße 5, 13353 Berlin"),
            ort(OHNE_NAMEN, Kategorie.SPAETI, 52.52, 13.405),
        )
        fun ids(s: String) = ortSuchen(orte, s, mitte).map { it.id }
        assertEquals(listOf("Café Mü", "Cafe Muller", "Zum Café Müller"), ids("cafe mü"))
        assertEquals(listOf("Späti"), ids("Müllerstrasse 5"))
        assertEquals(listOf("Späti"), ids("späti 13353"))
        for (s in listOf("", " ", "x", "kiosk", "café xyz", "?!")) assertTrue(s, ids(s).isEmpty())
        assertEquals(1, ortSuchen(orte, "cafe", null, 1).size)
    }

    @Test fun zufallstour() {
        val arten = listOf(Kategorie.SPAETI, Kategorie.BAR, Kategorie.NATUR, Kategorie.IMBISS)
        val orte = (0 until 400).map { i ->
            ort("o$i", arten[i % 4], 52.50 + (i / 20) * 0.002, 13.37 + (i % 20) * 0.0035 + (i / 20) * 0.0002, if (i % 3 == 0) "Mo-Su off" else null)
        }
        val abend = zeit("2027-01-13T21:00")
        for (km in listOf(2, 4, 6)) for (saat in 1..40) {
            val t = tourPlanen(orte, setOf(Schild.SPAETI, Schild.BAR, Schild.NATUR), emptySet(), mitte, km, abend, kotlin.random.Random(saat))!!
            assertEquals(3, t.stationen.map { it.id }.toSet().size)
            assertTrue(t.rest(mitte) in km * 500.0..km * 1000.0)
            // Kein Park im Dunkeln, nichts Geschlossenes, nichts Abgewähltes, und beide übrigen Arten kommen vor.
            assertEquals(setOf(Kategorie.SPAETI, Kategorie.BAR), t.stationen.map { it.kategorie }.toSet())
            assertTrue(t.stationen.none { it.zeiten != null })
            val neu = andereStation(t, orte, emptySet(), mitte, abend, kotlin.random.Random(saat))!!
            assertTrue(neu.station !in t.stationen)
            assertEquals(t.stationen.drop(1), neu.stationen.drop(1))
        }
        assertNull(tourPlanen(orte, setOf(Schild.NATUR), emptySet(), mitte, 4, abend))
        assertEquals(listOf(Schild.SPAETI, Schild.BAR, Schild.ESSEN), tourArten(orte, emptySet(), mitte, abend))
    }

    @Test fun tourPrueftDieAnkunftszeit() {
        fun ok(k: Kategorie, s: String, zeiten: String? = null) = geeignet(ort("x", k, 52.52, 13.405, zeiten), zeit(s))
        assertFalse(ok(Kategorie.RESTAURANT, "2027-01-13T00:30"))
        assertTrue(ok(Kategorie.RESTAURANT, "2027-01-13T00:30", "24/7"))
        assertTrue(ok(Kategorie.IMBISS, "2027-01-13T00:30"))
        assertTrue(ok(Kategorie.IMBISS, "2027-01-13T12:30"))
        assertFalse(ok(Kategorie.NATUR, "2027-01-13T22:00", "24/7"))
        // Schließt um 21:30: jetzt offen, als letzte Station aber zu.
        val orte = (1..3).map { ort("bar$it", Kategorie.BAR, 52.52 + it * 0.004, 13.405, "Mo-Su 18:00-21:30") }
        assertNull(tourPlanen(orte, setOf(Schild.BAR), emptySet(), mitte, 4, zeit("2027-01-13T21:00")))
        assertEquals(3, tourPlanen(orte, setOf(Schild.BAR), emptySet(), mitte, 4, zeit("2027-01-13T18:30"))!!.stationen.size)
        // Zu lange geblieben: statt der geschlossenen Bar kommt die offene.
        val offen = ort("offen", Kategorie.BAR, 52.524, 13.411, "24/7")
        val t = Tour(orte, setOf(Schild.BAR), aufgedeckt = true)
        val n = weiter(t, orte + offen, emptySet(), orte[0].punkt, zeit("2027-01-13T22:00"))
        assertEquals("offen", n.station.id)
        assertEquals(1, n.stelle)
        assertFalse(n.aufgedeckt)
    }

    @Test fun spielkarteVerraetKeineStation() {
        val bar = ort("bar", Kategorie.BAR, 52.52, 13.405)
        val spaeter = ort("geheim", Kategorie.SPAETI, 52.521, 13.405, "24/7")
        val platte = ort("Tischtennisplatten", Kategorie.TISCHTENNIS, 52.5215, 13.405)
        val imbiss = ort("imbiss", Kategorie.IMBISS, 52.5205, 13.405, "24/7")
        val t = Tour(listOf(bar, spaeter, ort("ende", Kategorie.CAFE, 52.53, 13.405)), setOf(Schild.BAR))
        fun texte(s: String) = empfehlungen(bar, listOf(bar, spaeter, platte, imbiss), t, zeit(s)).drop(1)
        assertEquals(listOf("170 m weiter: Tischtennisplatten", "60 m weiter: imbiss (Imbiss)"), texte("2027-06-13T18:00"))
        assertEquals(listOf("60 m weiter: imbiss (Imbiss)"), texte("2027-01-13T22:00"))
        val besser = ort("besser", Kategorie.IMBISS, 52.522, 13.405, "24/7")
        val tipps = empfehlungen(bar, listOf(bar, spaeter, imbiss, besser), t, zeit("2027-01-13T22:00"), setOf("besser"))
        assertEquals(listOf("220 m weiter: besser (Imbiss, erkundet)"), tipps.drop(1))
    }

    @Test fun tourUebersteheNeustart() {
        val o = ort("a", Kategorie.RESTAURANT, 52.52, 13.405, "24/7").copy(kueche = "Pizza", draussen = true, adresse = "Weg 1")
        val t = Tour(listOf(o, o.copy(id = "b"), o.copy(id = "c")), setOf(Schild.ESSEN, Schild.BAR), 1, true, true, 5)
        assertEquals(t, tourLesen(tourSchreiben(t)))
    }

    @Test fun osmZusatzdaten() {
        fun f(tags: String) = """{"geometry":{"coordinates":[13.4,52.5]},"properties":{"osm_type":"N","osm_id":1,$tags}}"""
        val l = osmLesen("""{"features":[${f(""""name":"X","amenity":"restaurant","cuisine":"pizza; italian;quatsch","outdoor_seating":"yes"""")},
            ${f(""""name":null,"leisure":"pitch","sport":"table_tennis"""")},${f(""""name":"Y","leisure":"pitch","sport":"soccer"""")}]}""")
        assertEquals(listOf(Kategorie.RESTAURANT, Kategorie.TISCHTENNIS), l.map { it.kategorie })
        assertEquals("Pizza, italienisch", l[0].kueche)
        assertTrue(l[0].draussen)
        assertEquals("Tischtennisplatten", l[1].name)
    }

    @Test fun gluecksradHaeltAufDemGezogenenFeld() {
        for (n in 1..12) for (feld in 0 until n) for (start in listOf(0f, 77f, -950f, 3600f)) for (v in listOf(-0.35f, 0f, 0.35f)) {
            val rechts = radZiel(start, feld, n, v, true)
            val links = radZiel(start, feld, n, v, false)
            assertEquals("$n/$feld", feld, radFeld(rechts, n))
            assertEquals("$n/$feld", feld, radFeld(links, n))
            assertTrue(rechts - start in 1440f..2160f && start - links in 1440f..2160f)
        }
    }
}
