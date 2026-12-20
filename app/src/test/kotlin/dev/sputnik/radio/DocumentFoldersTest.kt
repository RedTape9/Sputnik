package dev.sputnik.radio

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val AUTHORITY = "dev.sputnik.test.documents"

/** Just enough of a document provider: one folder whose files live in a directory of the test. */
class FolderProvider : ContentProvider() {
    private val home get() = File(context!!.cacheDir, "picked").apply { mkdirs() }
    private fun file(uri: Uri) = File(home, DocumentsContract.getDocumentId(uri).substringAfter("root/", ""))

    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val uri = extras?.getParcelable("uri", Uri::class.java) ?: return null
        return when (method) {
            "android:createDocument" -> {
                if (refuse) throw SecurityException("no grant")
                val name = extras.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME)!!
                File(home, name).createNewFile()
                Bundle().apply { putParcelable("uri", DocumentsContract.buildDocumentUriUsingTree(uri, "root/$name")) }
            }
            "android:deleteDocument" -> Bundle().also { file(uri).delete() }
            else -> null
        }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val rows = MatrixCursor(projection ?: arrayOf(DocumentsContract.Document.COLUMN_SIZE))
        val target = file(uri)
        if (target.exists()) rows.addRow(arrayOf<Any>(if (projection?.single() == DocumentsContract.Document.COLUMN_SIZE) target.length() else "Picked"))
        return rows
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.parseMode(mode))

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object { var refuse = false }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DocumentFoldersTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val tree = DocumentsContract.buildTreeDocumentUri(AUTHORITY, "root/").toString()
    private val fetched get() = File(context.cacheDir, "fetched.mp3").apply { writeBytes(ByteArray(4321) { 7 }) }

    @Before fun aFolderWasPicked() {
        FolderProvider.refuse = false
        Robolectric.buildContentProvider(FolderProvider::class.java).create(ProviderInfo().apply { authority = AUTHORITY })
    }

    @Test fun anEpisodeIsWrittenIntoThePickedFolderAndCanBeMeasuredAndDeleted() {
        val folders = DocumentFolders(context)
        val address = folders.put(tree, fetched, "The Daily - One.mp3", "audio/mpeg")
        assertNotNull(address)
        assertTrue(address!!.startsWith("content://$AUTHORITY/tree/"))
        val written = File(File(context.cacheDir, "picked"), "The Daily - One.mp3")
        assertEquals(4321L, written.length())
        assertEquals(7, written.readBytes().last().toInt())
        assertEquals(4321L, folders.size(address))
        assertEquals("Picked", folders.name(tree))
        folders.delete(address)
        assertFalse(written.exists())
        assertNull(folders.size(address))
    }

    @Test fun aFolderWhoseGrantIsGoneGivesNoAddressInsteadOfFailing() {
        FolderProvider.refuse = true
        assertNull(DocumentFolders(context).put(tree, fetched, "One.mp3", "audio/mpeg"))
        assertNull(DocumentFolders(context).put("content://nobody.there/tree/x", fetched, "One.mp3", "audio/mpeg"))
    }
}
