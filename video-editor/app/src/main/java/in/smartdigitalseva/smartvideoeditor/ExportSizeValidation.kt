package com.smartdigitalseva.smartvideoeditor

/**
 * Returns true only when a non-empty output has exactly the expected byte count.
 * Used for both the private export copy and its published MediaStore copy.
 */
internal fun matchesExpectedExportSize(expectedBytes: Long, actualBytes: Long): Boolean =
    expectedBytes > 0L && actualBytes == expectedBytes
