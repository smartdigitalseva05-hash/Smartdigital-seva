package com.smartdigitalseva.smartvideoeditor

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineKeyValidationTest {
    @Test fun acceptsMatchingUniqueKeys() {
        assertTrue(TimelineKeyValidation.isValidSavedKeys(listOf("clip-a", "clip-b"), 2))
    }

    @Test fun acceptsEmptyTimeline() {
        assertTrue(TimelineKeyValidation.isValidSavedKeys(emptyList(), 0))
    }

    @Test fun rejectsMissingKeys() {
        assertFalse(TimelineKeyValidation.isValidSavedKeys(null, 1))
    }

    @Test fun rejectsWrongKeyCount() {
        assertFalse(TimelineKeyValidation.isValidSavedKeys(listOf("clip-a"), 2))
    }

    @Test fun rejectsDuplicateKeys() {
        assertFalse(TimelineKeyValidation.isValidSavedKeys(listOf("same", "same"), 2))
    }

    @Test fun rejectsBlankKeys() {
        assertFalse(TimelineKeyValidation.isValidSavedKeys(listOf(" "), 1))
    }

    @Test fun rejectsKeysLongerThanEightyCharacters() {
        assertFalse(TimelineKeyValidation.isValidSavedKeys(listOf("x".repeat(81)), 1))
    }
}
