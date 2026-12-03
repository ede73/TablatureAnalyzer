package org.tablatureanalyzer.app

import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TabAutosaveStoreTest {
    @Test
    fun largeEditableProjectSurvivesDesktopAutosaveRoundTrip() {
        val directory = Files.createTempDirectory("tab-autosave-test").toFile()
        try {
            val document = TabDocument(
                tuning = listOf(64, 59, 55, 50, 45, 40),
                events = List(1_000) { index -> TabEvent(listOf(index % 24, null, null, null, null, null)) }
            )
            val encoded = TabCodec.encodeInternal(document)
            assertTrue(encoded.length > 8_192)

            val store = TabAutosaveStore(directory.resolve("last-tab.ta"))
            store.write(encoded)

            val restored = TabCodec.parse(store.read()!!)
            assertEquals(document.events, restored.events)
            assertEquals(encoded, store.read())
        } finally {
            directory.deleteRecursively()
        }
    }
}
