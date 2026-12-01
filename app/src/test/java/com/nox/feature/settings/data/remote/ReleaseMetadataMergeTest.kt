package com.nox.feature.settings.data.remote

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseMetadataMergeTest {
    @Test
    fun bundledReleaseOwnsPublishedDateAndNotesWhileRemoteKeepsDownloadAsset() {
        val asset = UpdateAsset("AiMax-arm64-1.0.7.apk", "https://example.invalid/a.apk", 10L, null)
        val remote = VersionUpdate(
            tag = "v1.0.7",
            changelog = "wrong remote body",
            asset = asset,
            publishedAt = "2026-11-29T22:47:00Z",
            summary = "wrong remote summary",
            versionCode = 201
        )
        val bundled = VersionUpdate(
            tag = "v1.0.7",
            changelog = "bundled body",
            publishedAt = "2026-11-30",
            summary = "bundled summary",
            items = listOf(ChangelogItem("item", "detail", "fixed"))
        )

        val merged = preferBundledReleaseMetadata(remote, bundled)

        assertEquals("2026-11-30", merged.publishedAt)
        assertEquals("bundled body", merged.changelog)
        assertEquals("bundled summary", merged.summary)
        assertEquals(bundled.items, merged.items)
        assertEquals(asset, merged.asset)
        assertEquals(201, merged.versionCode)
    }

    @Test
    fun bundledTagParsingRejectsProtectionAndBuildTags() {
        assertEquals("1.0.7", com.nox.feature.settings.presentation.component.parseVersionTag("v1.0.7"))
        assertEquals(null, com.nox.feature.settings.presentation.component.parseVersionTag("pre-merge-upstream-b240c97"))
        assertEquals(null, com.nox.feature.settings.presentation.component.parseVersionTag("manual-2-2-g04bc2fa"))
    }
}
