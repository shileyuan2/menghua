package com.menghua.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubReleasesTest {

    @Test
    fun parsesGitHubRepoForms() {
        assertEquals("silence/menghua", GitHubReleases.parseRepo("github:silence/menghua").toString())
        assertEquals("silence/menghua", GitHubReleases.parseRepo("silence/menghua").toString())
        assertEquals(
            "silence/menghua",
            GitHubReleases.parseRepo("https://github.com/silence/menghua.git").toString()
        )
        assertNull(GitHubReleases.parseRepo("https://example.com/menghua/update.json"))
        assertNull(GitHubReleases.parseRepo(""))
    }

    @Test
    fun normalizesReleaseTags() {
        assertEquals("1.2.0", GitHubReleases.normalizeVersion("v1.2.0"))
        assertEquals("1.2.0", GitHubReleases.normalizeVersion("1.2.0"))
        assertEquals("1.2.0", GitHubReleases.normalizeVersion("v1.2.0-beta.1"))
        assertNull(GitHubReleases.normalizeVersion("latest"))
    }

    @Test
    fun comparesSemanticVersions() {
        assertTrue(GitHubReleases.isNewer("1.2.0", "1.1.0"))
        assertTrue(GitHubReleases.isNewer("1.10.0", "1.9.0"))
        assertTrue(GitHubReleases.isNewer("2.0", "1.99.99"))
        assertFalse(GitHubReleases.isNewer("1.2.0", "1.2.0"))
        assertFalse(GitHubReleases.isNewer("1.1.9", "1.2.0"))
    }
}
