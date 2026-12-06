package com.tagflow.ui.library

import com.tagflow.domain.model.TagField
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchEditPatchTest {

    @Test
    fun `blank fields are ignored`() {
        val patch = buildBatchPatch(
            mapOf(
                TagField.TITLE to "  ",
                TagField.ARTIST to "",
                TagField.ALBUM to "  Disco  "
            )
        )

        assertEquals(mapOf(TagField.ALBUM to "Disco"), patch.setFields)
    }

    @Test
    fun `numeric values are normalized`() {
        val patch = buildBatchPatch(
            mapOf(
                TagField.YEAR to " 2024 ",
                TagField.TRACK_NUMBER to "007",
                TagField.DISC_NUMBER to "1"
            )
        )

        assertEquals("2024", patch.setFields[TagField.YEAR])
        assertEquals("7", patch.setFields[TagField.TRACK_NUMBER])
        assertEquals("1", patch.setFields[TagField.DISC_NUMBER])
    }

    @Test
    fun `invalid numeric value throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            buildBatchPatch(mapOf(TagField.TRACK_NUMBER to "dos"))
        }
    }

    @Test
    fun `negative numeric value throws`() {
        assertThrows(IllegalArgumentException::class.java) {
            buildBatchPatch(mapOf(TagField.YEAR to "-1"))
        }
    }

    @Test
    fun `text values keep internal text and trim edges`() {
        val patch = buildBatchPatch(
            mapOf(TagField.COMMENT to "  Hola mundo  ")
        )

        assertEquals("Hola mundo", patch.setFields[TagField.COMMENT])
    }

    @Test
    fun `empty map produces empty patch`() {
        assertTrue(buildBatchPatch(emptyMap()).isEmpty)
    }
}
