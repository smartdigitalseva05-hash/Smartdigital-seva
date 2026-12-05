package com.smartdigitalseva.smartvideoeditor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportSizeValidationTest {
    @Test fun acceptsExactNonEmptyCopy() {
        assertTrue(matchesExpectedExportSize(1024L, 1024L))
    }

    @Test fun rejectsEmptySource() {
        assertFalse(matchesExpectedExportSize(0L, 0L))
    }

    @Test fun rejectsEmptyCopy() {
        assertFalse(matchesExpectedExportSize(1024L, 0L))
    }

    @Test fun rejectsTruncatedCopy() {
        assertFalse(matchesExpectedExportSize(1024L, 900L))
    }

    @Test fun rejectsOversizedCopy() {
        assertFalse(matchesExpectedExportSize(1024L, 1100L))
    }

    @Test fun rejectsNegativeSizes() {
        assertFalse(matchesExpectedExportSize(-1L, -1L))
    }
}
