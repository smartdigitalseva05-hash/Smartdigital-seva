package com.smartdigitalseva.smartvideoeditor

/** Validates non-destructive trim bounds before preview or export. */
internal object TrimRangeValidation {
    fun isValid(startMs: Long, endMs: Long?, durationMs: Long? = null): Boolean {
        if (startMs < 0L) return false
        if (endMs != null && endMs <= startMs) return false
        val knownDuration = durationMs?.takeIf { it > 0L } ?: return true
        if (startMs >= knownDuration) return false
        if (endMs != null && endMs > knownDuration) return false
        return true
    }
}
