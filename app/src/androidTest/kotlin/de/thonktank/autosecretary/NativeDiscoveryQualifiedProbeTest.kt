package de.thonktank.autosecretary

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith


// TEMPORARY #510 discovery probe. Remove before merge.
@RunWith(AndroidJUnit4::class)
class NativeDiscoveryQualifiedProbeTest {
    @org.junit.Test fun mustActuallyFail() { error("510 qualified discovery negative probe") }
}
