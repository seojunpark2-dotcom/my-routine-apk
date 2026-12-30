package com.example.myroutine

import java.io.ByteArrayOutputStream
import java.io.InputStream

internal class ImportTooLarge : IllegalArgumentException()

internal fun InputStream.readImportText(): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > 5 * 1024 * 1024) throw ImportTooLarge()
        output.write(buffer, 0, count)
    }
    return output.toByteArray().decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")
}

internal fun pastedTitles(text: String): List<String> =
    text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinct().toList()
