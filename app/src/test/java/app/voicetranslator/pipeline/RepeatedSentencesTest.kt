package app.voicetranslator.pipeline

import org.junit.Assert.assertEquals
import org.junit.Test

class RepeatedSentencesTest {
    @Test
    fun `a sentence the model doubled is kept once`() {
        assertEquals("Gracias.", dropRepeatedSentences("Thank you.", "Gracias. Gracias."))
    }

    @Test
    fun `the doubled sentence is dropped inside a longer translation`() {
        assertEquals(
            "Gracias. ¿Cuánto cuesta un billete al aeropuerto?",
            dropRepeatedSentences(
                "Thank you. How much is a ticket to the airport?",
                "Gracias. Gracias. ¿Cuánto cuesta un billete al aeropuerto?",
            ),
        )
    }

    @Test
    fun `a repeat the speaker really said stays`() {
        assertEquals("Gracias. Gracias.", dropRepeatedSentences("Thanks. Thanks.", "Gracias. Gracias."))
    }

    @Test
    fun `ordinary translations are unchanged`() {
        val out = "Está a dos calles de aquí, a la izquierda."
        assertEquals(out, dropRepeatedSentences("It's two blocks from here, on the left.", out))
        assertEquals("¡Gracias!", dropRepeatedSentences("Thank you!", "¡Gracias!"))
    }

    @Test
    fun `different sentences in a row are kept`() {
        assertEquals("Hola. Gracias.", dropRepeatedSentences("Hi. Thanks.", "Hola. Gracias."))
    }
}
