package org.fossify.filemanager.helpers

import java.io.IOException
import java.io.OutputStream

/** Do not acknowledge a save until buffered data and the underlying stream have closed successfully. */
internal fun writeEditedText(
    openOutput: () -> OutputStream?,
    text: String,
    encoding: TextEncoding = TextEncoding.UTF_8
) {
    // Encode first, so that running out of memory cannot leave a truncated document behind.
    val bytes = encoding.encode(text)
    val output = openOutput() ?: throw IOException("Cannot open document for writing")
    output.use { it.write(bytes) }
}
