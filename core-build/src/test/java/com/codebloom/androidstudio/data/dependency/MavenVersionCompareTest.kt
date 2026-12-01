package com.codebloom.androidstudio.data.dependency

import com.codebloom.androidstudio.domain.dependency.MavenVersion
import org.junit.Assert.assertTrue
import org.junit.Test

class MavenVersionCompareTest {
    @Test fun releaseBeatsSnapshot() {
        assertTrue(MavenVersion.compare("1.0.0", "1.0.0-SNAPSHOT") > 0)
    }
    @Test fun numericCompare() {
        assertTrue(MavenVersion.compare("2.0.0", "1.9.9") > 0)
    }
    @Test fun rcBeatsBeta() {
        assertTrue(MavenVersion.compare("1.0-rc1", "1.0-beta1") > 0)
    }
}
