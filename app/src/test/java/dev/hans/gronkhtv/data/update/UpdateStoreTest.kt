package dev.hans.gronkhtv.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 6h-Drosselung der Update-Pruefung. */
class UpdateStoreTest {

    @Test
    fun `erster start prueft`() {
        assertTrue(UpdateStore.shouldCheck(0L, 1_000L))
    }

    @Test
    fun `innerhalb von 6h kein check`() {
        assertFalse(UpdateStore.shouldCheck(1_000L, 1_000L + 3_600_000L))
    }

    @Test
    fun `nach 6h wieder check`() {
        assertTrue(UpdateStore.shouldCheck(1_000L, 1_000L + UpdateStore.SIX_HOURS))
    }
}
