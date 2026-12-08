package de.thonktank.autosecretary

import android.os.Trace

/** Experimental source-set diagnostics; section names carry no task text or identifiers. */
internal inline fun <T> cardPrototypeTrace(section: String, block: () -> T): T {
    Trace.beginSection(section)
    return try {
        block()
    } finally {
        Trace.endSection()
    }
}
