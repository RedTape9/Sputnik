package dev.sputnik.radio

import java.nio.charset.Charset
import org.junit.Assert.*
import org.junit.Test

class NowPlayingTest {
    private val cyrillic = Charset.forName("windows-1251")
    private fun latin(bytes: ByteArray) = String(bytes, Charsets.ISO_8859_1)

    @Test fun artistAndTitleAreSplitOnTheFirstSpacedDash() {
        assertEquals(Track("Daft Punk", "Get Lucky"), parseTrack("Daft Punk - Get Lucky"))
        assertEquals(Track("A", "B - C (Live)"), parseTrack("A - B - C (Live)"))
        assertEquals(Track("Кино", "Группа крови"), parseTrack("Кино – Группа крови"))
        assertEquals(Track("Ария", "Штиль"), parseTrack("Ария — Штиль"))
        assertEquals(Track("Jay-Z", "99 Problems"), parseTrack("Jay-Z - 99 Problems"))
    }

    @Test fun surroundingAndRepeatedWhitespaceIsCollapsed() {
        assertEquals(Track("Daft Punk", "Get Lucky"), parseTrack("  Daft   Punk -\tGet  Lucky \n"))
    }

    @Test fun textWithoutSeparatorIsATitleWithoutArtist() {
        assertEquals(Track(null, "Вечерние новости"), parseTrack("Вечерние новости"))
        assertEquals(Track(null, "Non-Stop"), parseTrack("Non-Stop"))
        assertEquals(Track(null, "Get Lucky"), parseTrack(" - Get Lucky"))
        assertEquals(Track(null, "Daft Punk"), parseTrack("Daft Punk - "))
    }

    @Test fun emptyAndPlaceholderTitlesCarryNoTrack() {
        listOf(null, "", "   ", "-", " - ", " — ", "Unknown", "unknown", "N/A", "n/a", "...", "***", "?")
            .forEach { assertNull("'$it'", parseTrack(it)) }
        assertEquals(Track(null, "1979"), parseTrack("1979"))
    }

    @Test fun labelJoinsArtistAndTitleOrShowsTheTitleAlone() {
        assertEquals("Кино — Группа крови", Track("Кино", "Группа крови").label)
        assertEquals("Новости", Track(null, "Новости").label)
    }

    @Test fun streamTitleIsExtractedFromARawIcyBlock() {
        assertEquals("Artist - It's Title", extractStreamTitle("StreamTitle='Artist - It's Title';StreamUrl='';"))
        assertEquals("Кино - Пачка сигарет", extractStreamTitle("StreamUrl='http://x';StreamTitle='Кино - Пачка сигарет';"))
        assertEquals("Rock 'n' Roll", extractStreamTitle("StreamTitle='Rock 'n' Roll'"))
        assertEquals("", extractStreamTitle("StreamTitle='';StreamUrl='';"))
        assertNull(extractStreamTitle("StreamUrl='http://x';"))
        assertNull(extractStreamTitle(""))
    }

    @Test fun icyBytesAreDecodedAsUtf8WhenValid() {
        assertEquals("Кино - Группа крови", decodeIcyTitle("Кино - Группа крови".toByteArray()))
        assertEquals("Motörhead - Björk Café", decodeIcyTitle("Motörhead - Björk Café".toByteArray()))
        assertEquals("Plain - ASCII", decodeIcyTitle("Plain - ASCII".toByteArray()))
        assertEquals("", decodeIcyTitle(ByteArray(0)))
    }

    @Test fun icyBytesThatAreNotUtf8FallBackToCyrillicOrLatin() {
        assertEquals("Кино - Группа крови", decodeIcyTitle("Кино - Группа крови".toByteArray(cyrillic)))
        assertEquals("DJ Smash - Московский Бит 2", decodeIcyTitle("DJ Smash - Московский Бит 2".toByteArray(cyrillic)))
        assertEquals("Motörhead - Björk Café", decodeIcyTitle("Motörhead - Björk Café".toByteArray(Charsets.ISO_8859_1)))
    }

    @Test fun cyrillicReadAsLatinIsRepaired() {
        assertEquals("Кино - Группа крови", repairCyrillic(latin("Кино - Группа крови".toByteArray(cyrillic))))
        assertEquals("Ёлка - Прованс", repairCyrillic(latin("Ёлка - Прованс".toByteArray(cyrillic))))
        assertEquals("Океан Ельзи - Обійми", repairCyrillic(latin("Океан Ельзи - Обійми".toByteArray(cyrillic))))
        assertEquals("DJ Грув - Служебный роман (Remix)", repairCyrillic(latin("DJ Грув - Служебный роман (Remix)".toByteArray(cyrillic))))
    }

    @Test fun doubleDecodedUtf8CyrillicIsRepaired() {
        assertEquals("Кино - Группа крови", repairCyrillic(latin("Кино - Группа крови".toByteArray())))
    }

    @Test fun genuineLatinAsciiAndAlreadyCyrillicTextIsLeftUntouched() {
        listOf("Motörhead - Björk Café", "Señor Coconut - Él Baile Alemán", "Sigur Rós - Hoppípolla", "Plain - ASCII",
            "Кино - Группа крови", "Beyoncé", "à", "Tom & Jerry © 2020", "").forEach { assertEquals(it, repairCyrillic(it)) }
    }

    @Test fun mojibakeFromAStreamBecomesAReadableTrack() {
        val raw = latin("StreamTitle='Земфира - Хочешь?';StreamUrl='';".toByteArray(cyrillic))
        assertEquals(Track("Земфира", "Хочешь?"), parseTrack(repairCyrillic(extractStreamTitle(raw)!!)))
    }
}
