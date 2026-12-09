package de.thonktank.autosecretary

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.runner.RunWith
import org.junit.Test
import org.junit.Test as JUnitTest

// TEMPORARY #510 discovery probe. Remove before merge.
@RunWith(AndroidJUnit4::class)
class NativeDiscoveryMixedProbeTest {
    @Test fun ordinaryControl() = Unit
    @org.junit.Test fun qualifiedMixed() = Unit
    @JUnitTest fun aliasMixed() = Unit
    @Suppress("unused") @Test fun sameLineMixed() = Unit
}
