package de.aktivitaeten.app

import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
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
        assertEquals(listOf("offen"), filtern(orte, mitte, Filter(Kategorie.BAR, 1000, true), t).map { it.ort.id })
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
        // Weit entfernt hilft "offen" nicht mehr.
        assertEquals("nah", bar(orte.map { if (it.id == "offen") it.copy(punkt = Punkt(52.58, 13.405)) else it }))
    }

    @Test fun biergartenNurImSommerSicher() {
        val b = ort("b", Kategorie.BAR, 52.5, 13.4, "Mo-Su 12:00-22:00").copy(nurSommer = true)
        assertEquals(Status.UNBEKANNT, b.status(zeit("2026-12-24T14:00")))
        assertEquals(Status.OFFEN, b.status(zeit("2027-07-14T14:00")))
        assertTrue(eislaufenSpaeter(zeit("2026-12-24T22:00")))
        assertFalse(eislaufenSpaeter(zeit("2026-12-24T12:00")))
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
}
