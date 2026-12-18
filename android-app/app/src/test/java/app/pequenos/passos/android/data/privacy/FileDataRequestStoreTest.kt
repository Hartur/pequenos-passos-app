package app.pequenos.passos.android.data.privacy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileDataRequestStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun savesLoadsAndClears() {
        val store = FileDataRequestStore.forAccount(folder.root, "acc-1")
        assertNull(store.load())
        store.save(StoredDataRequest("r1", "PENDING", null))
        store.save(StoredDataRequest("r1", "READY", "2026-12-25T10:00:00Z"))
        assertEquals(StoredDataRequest("r1", "READY", "2026-12-25T10:00:00Z"), store.load())
        store.clear()
        assertNull(store.load())
    }

    @Test fun eachAccountHasItsOwnFile() {
        val a = FileDataRequestStore.forAccount(folder.root, "a")
        val b = FileDataRequestStore.forAccount(folder.root, "b")
        a.save(StoredDataRequest("ra", "READY"))
        assertNull(b.load())
        b.clear()
        assertEquals("ra", a.load()?.id)
    }

    @Test fun aCorruptFileReadsAsNoRequest() {
        File(folder.root, "data-request-x.json").writeText("{não é json")
        assertNull(FileDataRequestStore.forAccount(folder.root, "x").load())
    }
}
