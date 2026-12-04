package com.smartdigitalseva.smartvideoeditor

/**
 * Pure validation for persisted timeline clip keys.
 * A valid key list must align one-to-one with clips and contain unique,
 * non-empty keys of at most 80 characters.
 */
internal object TimelineKeyValidation {
    fun isValidSavedKeys(keys: List<String>?, clipCount: Int): Boolean {
        if (keys == null || clipCount < 0 || keys.size != clipCount) return false
        if (keys.any { it.isBlank() || it.length > 80 }) return false
        return keys.toSet().size == keys.size
    }
}
