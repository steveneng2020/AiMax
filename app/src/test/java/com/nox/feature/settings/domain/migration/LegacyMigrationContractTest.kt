package com.nox.feature.settings.domain.migration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 迁移约束的纯逻辑测试。真实复制依赖宿主 root 与真实目录，只能真机验证；
 * 这里锁住「哪些目录复制、哪些移走、旧包名与工作目录不变」这些一旦改错就会丢数据的约定。
 */
class LegacyMigrationContractTest {

    @Test
    fun legacyPackageStaysComAigo() {
        assertEquals("com.aigo", LegacyMigrationContract.LEGACY_PACKAGE)
        assertEquals("/data/user/0/com.aigo", LegacyMigrationContract.LEGACY_DATA_DIR)
    }

    @Test
    fun workDirKeepsAiGoParentAndRenamesOnlyChild() {
        assertEquals(
            "/storage/emulated/0/Download/AiGo/AiGo开发",
            LegacyMigrationContract.LEGACY_WORK_DIR
        )
        assertEquals(
            "/storage/emulated/0/Download/AiGo/AiMax开发",
            LegacyMigrationContract.LEGACY_WORK_DIR_TARGET
        )
        // 父目录必须一致：同处还要放其他项目开发目录。
        assertEquals(
            LegacyMigrationContract.LEGACY_WORK_DIR.substringBeforeLast('/'),
            LegacyMigrationContract.LEGACY_WORK_DIR_TARGET.substringBeforeLast('/')
        )
    }

    @Test
    fun copiesAllUserDataDirectories() {
        val dirs = LegacyMigrationContract.COPY_DIRS.toSet()
        // 会话与设置
        assertTrue("databases" in dirs)
        assertTrue("shared_prefs" in dirs)
        // 技能、插件、记忆、提示词、工作区项目都在 files 下
        assertTrue("files" in dirs)
    }

    @Test
    fun neverCopiesSystemManagedDirectories() {
        val dirs = LegacyMigrationContract.COPY_DIRS.toSet()
        listOf("cache", "code_cache", "lib", "app_flutter").forEach {
            assertTrue("不应复制 $it", it !in dirs)
        }
    }

    @Test
    fun staleDirsOnlyCoverEmptyDefaultsGeneratedOnFirstLaunch() {
        val stale = LegacyMigrationContract.STALE_DIRS.toSet()
        assertTrue("databases" in stale)
        assertTrue("shared_prefs" in stale)
        assertTrue("files" in stale)
        // 不能把 cache 之类移走：移到备份目录没有意义，还会拖慢迁移。
        assertTrue("cache" !in stale)
    }

    @Test
    fun workDirCandidatesCoverCommonLayoutsWithoutAssumingOne() {
        val candidates = LegacyMigrationContract.WORK_DIR_CANDIDATES
        // 不能只列一种：用户布局各不相同，迁移页靠探测来决定显示哪个。
        assertTrue(candidates.size >= 2)
        assertTrue(candidates.all { it.startsWith("/storage/emulated/0/Download/") })
        assertTrue(
            "旧布局应在候选里",
            "/storage/emulated/0/Download/AiGo/AiGo开发" in candidates
        )
    }

    @Test
    fun verifyReportDefaultsToNoWorkDirAction() {
        // 默认不做事：迁移页勾选才会改名，避免替用户改掉他们没预期的目录。
        assertEquals("none", LegacyMigrationContract.VerifyReport().workDirAction)
    }
}
