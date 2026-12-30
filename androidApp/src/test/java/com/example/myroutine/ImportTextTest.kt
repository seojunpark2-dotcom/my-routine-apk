package com.example.myroutine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.nio.charset.CharacterCodingException

class ImportTextTest {
    @Test fun readsKoreanAndIgnoresOnlyLeadingUtf8Bom() {
        assertEquals("한글\uFEFF", "\uFEFF한글\uFEFF".byteInputStream().readImportText())
    }

    @Test fun rejectsOversizeOrInvalidInputInsteadOfReturningPartialText() {
        val size = 5 * 1024 * 1024
        assertEquals(size, ByteArray(size).inputStream().readImportText().length)
        assertThrows(IllegalArgumentException::class.java) { ByteArray(size + 1).inputStream().readImportText() }
        assertThrows(CharacterCodingException::class.java) { byteArrayOf(0xC2.toByte()).inputStream().readImportText() }
    }

    @Test fun oneTitlePerNonBlankLineKeepsOrderAndPunctuation() {
        assertEquals(listOf("걷기", "집, 청소", "+ 영어"),
            pastedTitles("  걷기\r\n집, 청소 \n\n\r + 영어  \n 걷기\n"))
        assertEquals(emptyList<String>(), pastedTitles("   \n\r  "))
    }
}
