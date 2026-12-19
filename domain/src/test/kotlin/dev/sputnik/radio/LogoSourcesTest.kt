package dev.sputnik.radio

import org.junit.Assert.assertEquals
import org.junit.Test

class LogoSourcesTest {
    @Test fun theDirectoryLogoComesFirstThenTheIconOfTheStationsWebsite() {
        assertEquals(
            listOf("https://cdn.example/logo.png", "https://www.nashe.ru/apple-touch-icon.png"),
            logoSources("https://cdn.example/logo.png", "https://www.nashe.ru/radio/live?x=1"),
        )
    }

    @Test fun withoutALogoTheWebsiteIconIsTheOnlyPlaceToLook() {
        assertEquals(listOf("https://amgradio.ru/apple-touch-icon.png"), logoSources("", "https://amgradio.ru/"))
    }

    @Test fun withoutLogoAndWithoutASecureWebsiteThereIsNothingToLoad() {
        assertEquals(emptyList<String>(), logoSources("", ""))
        assertEquals(emptyList<String>(), logoSources(" ", "http://insecure.example/"))
    }
}
