package com.aryan.reader.comics.margin

import com.aryan.reader.comics.panels.PanelRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AlbumLayoutsTest {
    @get:Rule val folder = TemporaryFolder()

    private val layouts = mapOf(
        0 to emptyList(),
        3 to listOf(PanelRect(0f, 0f, 1f, 0.5f), PanelRect(0f, 0.51f, 0.48f, 1f)),
    )

    @Test fun layoutsAreReadBackAsWritten() {
        assertEquals(layouts, decodeLayouts(encodeLayouts(48, layouts), 48))
    }

    @Test fun anAlbumWhosePagesChangedStartsAgain() {
        assertTrue(decodeLayouts(encodeLayouts(48, layouts), 49).isEmpty())
        assertTrue(decodeLayouts("", 48).isEmpty())
        assertTrue(decodeLayouts("9 48\n0:", 48).isEmpty())
    }

    @Test fun aDamagedLineIsLeftOut() {
        val text = encodeLayouts(48, layouts) + "x:1\n7:1,2\n60:0,0,500,500\n8:500,0,100,500\n9:0,0,500,500\n"
        assertEquals(setOf(0, 3, 9), decodeLayouts(text, 48).keys)
    }

    @Test fun theStoreKeepsAlbumsApart() {
        val store = AlbumLayoutStore(folder.root)
        store.save("one", 48, layouts)
        assertEquals(layouts, store.load("one", 48))
        assertTrue(store.load("two", 48).isEmpty())
        store.save("one", 48, layouts + (5 to emptyList()))
        assertEquals(setOf(0, 3, 5), store.load("one", 48).keys)
    }

    @Test fun thePagesAroundTheReaderComeFirst() {
        assertEquals(listOf(5, 4, 6, 3, 7), layoutOrder(48, 5, emptySet()).take(5))
        assertEquals(listOf(1, 3), layoutOrder(4, 2, setOf(0, 2)))
    }
}
