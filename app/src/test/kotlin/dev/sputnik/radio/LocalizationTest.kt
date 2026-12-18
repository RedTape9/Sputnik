package dev.sputnik.radio

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalizationTest {
    @Test fun resolvesRegionalGermanRussianAndEnglishFallback() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        fun label(tags: String): String {
            val configuration = Configuration(context.resources.configuration)
            configuration.setLocales(LocaleList.forLanguageTags(tags))
            return context.createConfigurationContext(configuration).getString(R.string.favorites)
        }

        assertEquals("Favoriten", label("de-AT,ru"))
        assertEquals("Избранное", label("fr,ru"))
        assertEquals("Favorites", label("it"))
    }
}
