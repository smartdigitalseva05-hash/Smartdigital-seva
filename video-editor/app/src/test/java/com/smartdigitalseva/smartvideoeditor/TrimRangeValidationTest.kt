package com.smartdigitalseva.smartvideoeditor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrimRangeValidationTest {
    @Test fun acceptsFullClipWhenEndIsUnset() {
        assertTrue(TrimRangeValidation.isValid(0L, null, 12_000L))
    }

    @Test fun acceptsValidTrimInsideSourceDuration() {
        assertTrue(TrimRangeValidation.isValid(1_000L, 5_000L, 12_000L))
    }

    @Test fun rejectsNegativeStart() {
        assertFalse(TrimRangeValidation.isValid(-1L, 5_000L, 12_000L))
    }

    @Test fun rejectsEndAtOrBeforeStart() {
        assertFalse(TrimRangeValidation.isValid(5_000L, 5_000L, 12_000L))
        assertFalse(TrimRangeValidation.isValid(6_000L, 5_000L, 12_000L))
    }

    @Test fun rejectsStartAtOrAfterSourceEnd() {
        assertFalse(TrimRangeValidation.isValid(12_000L, null, 12_000L))
    }

    @Test fun rejectsEndBeyondSourceDuration() {
        assertFalse(TrimRangeValidation.isValid(1_000L, 12_001L, 12_000L))
    }

    @Test fun allowsUnknownDurationToBeValidatedByBoundsOnly() {
        assertTrue(TrimRangeValidation.isValid(1_000L, 5_000L, 0L))
    }
}
