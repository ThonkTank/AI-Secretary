package de.thonktank.autosecretary

import android.os.Trace

/** Trace labels are constant and never contain task data. */
internal inline fun <T> cardPrototypeTrace(section: String, block: () -> T): T {
    if (android.os.Build.VERSION.SDK_INT >= 29 && !Trace.isEnabled()) return block()
    Trace.beginSection(section)
    return try {
        block()
    } finally {
        Trace.endSection()
    }
}
