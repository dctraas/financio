package com.financio.app.ui.common

import java.io.ByteArrayOutputStream
import java.io.InputStream

const val MAX_IMPORT_BYTES = 25 * 1024 * 1024

/** The whole stream as UTF-8 text, or null when it is bigger than [maxBytes] - so a huge file cannot exhaust the app's memory. */
fun InputStream.readTextLimited(maxBytes: Int = MAX_IMPORT_BYTES): String? {
    val buffer = ByteArrayOutputStream()
    val chunk = ByteArray(8192)
    var total = 0
    while (true) {
        val read = read(chunk)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        buffer.write(chunk, 0, read)
    }
    return buffer.toString(Charsets.UTF_8.name())
}
