package dev.sputnik.radio

import java.io.File
import java.io.IOException
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpeechModelsTest {
    @get:Rule val folder = TemporaryFolder()
    private val content = ByteArray(200_000) { (it % 251).toByte() }
    private val print = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }
    private val model = SpeechModel("m", setOf(Spoken.EN), listOf(ModelFile("a.onnx", "u/a", 200_000, print), ModelFile("b.onnx", "u/b", 200_000, print)))
    private val asked = mutableListOf<Pair<String, Long>>()

    private fun store(resumes: Boolean = true, send: (Long) -> ByteArray = { content.copyOfRange(it.toInt(), content.size) }) =
        ModelStore(File(folder.root, "speech")) { address, from ->
            asked += address to from
            Delivery(resumes && from > 0, send(if (resumes) from else 0).inputStream())
        }

    @Test fun aModelIsReadyOnceAllItsFilesAreThere() {
        val store = store()
        assertFalse(store.ready(model))
        assertEquals(400_000, store.missing(model))
        val heard = mutableListOf<Long>()
        assertTrue(store.fetch(model) { heard += it })
        assertTrue(store.ready(model))
        assertEquals(0, store.missing(model))
        assertEquals(400_000, heard.last())
        assertEquals(heard.sorted(), heard)
        assertEquals(400_000, store.bytes())
        store.clear()
        assertFalse(store.ready(model))
        assertEquals(0, store.bytes())
    }

    @Test fun aBrokenOffDownloadGoesOnWhereItStopped() {
        assertThrows(IOException::class.java) { store { content.copyOf(150_000) }.fetch(model) }
        val store = store()
        assertEquals(250_000, store.missing(model))
        store.fetch(model)
        assertEquals(listOf("u/a" to 0L, "u/a" to 150_000L, "u/b" to 0L), asked)
        assertArrayEquals(content, store.file(model, model.files[0]).readBytes())
    }

    @Test fun aServerThatStartsOverIsUnderstood() {
        assertThrows(IOException::class.java) { store { content.copyOf(150_000) }.fetch(model) }
        val store = store(resumes = false)
        store.fetch(model)
        assertArrayEquals(content, store.file(model, model.files[0]).readBytes())
    }

    @Test fun aFileThatIsNotTheExpectedOneIsThrownAway() {
        val store = store { ByteArray(200_000) }
        assertThrows(IOException::class.java) { store.fetch(model) }
        assertEquals(0, store.bytes())
    }

    @Test fun stoppingKeepsWhatIsThere() {
        var rounds = 0
        val store = store()
        assertFalse(store.fetch(model, going = { rounds++ < 2 }))
        assertTrue(store.bytes() in 1..199_999)
    }

    @Test fun everyLanguageHasAModel() {
        assertEquals(GIGA_MODEL, modelFor(Spoken.RU))
        assertEquals(GIGA_MODEL, modelFor(Spoken.EN))
        assertEquals(COHERE_MODEL, modelFor(Spoken.DE))
        assertTrue((GIGA_MODEL.files + COHERE_MODEL.files).all { it.address.startsWith("https://") && it.sha256.length == 64 })
    }

    @Test fun writtenTextSurvivesStorage() {
        val made = OwnTranscript(Transcript(listOf(TranscriptLine(0, "Привет."), TranscriptLine(9_000, "Hallo „du“"))), 24_000, false, Spoken.DE)
        val entry = Started(Podcast("1", "Show", feed = "https://a.example/f"), Episode("e", "One", "https://a.example/1.mp3"))
        assertEquals(made, TranscriptStorage.decode(TranscriptStorage.encode(WrittenText(entry, made))))
        val published = WrittenText(entry, made.copy(text = Transcript(listOf(TranscriptLine(null, "Hi.", "Anna"))), published = true))
        assertEquals(published, TranscriptStorage.decodeWritten(TranscriptStorage.encode(published)))
        assertNull("a file of an earlier version names no episode", TranscriptStorage.decodeWritten("""{"spoken":"RU","doneMs":5,"complete":true,"lines":[{"at":0,"text":"x"}]}"""))
        assertNull(TranscriptStorage.decode("broken"))
        assertNull(TranscriptStorage.decode(""))
    }

    @Test fun songsAndTranscriptsTravelInTheBackup() {
        val entry = Started(Podcast("1", "Show", feed = "https://a.example/f"), Episode("e", "One", "https://a.example/1.mp3"))
        val backup = Backup(songs = Songs(listOf(Track("Queen", "Innuendo"))), texts = listOf(WrittenText(entry, OwnTranscript(Transcript(listOf(TranscriptLine(0, "Hallo."))), 5, true, Spoken.DE))))
        val back = BackupStorage.decode(BackupStorage.encode(backup))
        assertEquals(backup.songs, back?.songs)
        assertEquals(backup.texts, back?.texts)
        assertNull(BackupStorage.decode("""{"format":"sputnik-backup","version":1}""")?.texts)
    }
}
