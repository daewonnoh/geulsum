package com.myreader.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionComparatorTest {

    @Test
    fun `detects newer semantic versions including v prefix`() {
        assertTrue(VersionComparator.isRemoteNewer("0.9.0", "v0.9.1"))
        assertTrue(VersionComparator.isRemoteNewer("0.9.0", "v0.10.0"))
        assertTrue(VersionComparator.isRemoteNewer("0.9.0", "1.0.0"))
        assertTrue(VersionComparator.isRemoteNewer("0.1.0-mvp", "v0.9.0"))
    }

    @Test
    fun `returns false for same or older versions`() {
        assertFalse(VersionComparator.isRemoteNewer("0.9.0", "v0.9.0"))
        assertFalse(VersionComparator.isRemoteNewer("0.9.0", "0.9.0"))
        assertFalse(VersionComparator.isRemoteNewer("0.9.0", "v0.8.9"))
        assertFalse(VersionComparator.isRemoteNewer("1.0.0", "v0.9.9"))
    }

    @Test
    fun `handles prerelease ordering properly`() {
        assertTrue(VersionComparator.isRemoteNewer("0.9.0-beta.1", "0.9.0"))
        assertTrue(VersionComparator.isRemoteNewer("0.9.0-beta.1", "0.9.0-beta.2"))
        assertTrue(VersionComparator.isRemoteNewer("0.9.0-alpha", "0.9.0-beta"))
        assertFalse(VersionComparator.isRemoteNewer("0.9.0", "0.9.0-rc.1"))
    }

    @Test
    fun `normalizes leading v and whitespace`() {
        assertEquals("0.9.0", VersionComparator.normalize("  v0.9.0 "))
        assertEquals("1.2.3", VersionComparator.normalize("V1.2.3"))
    }
}
