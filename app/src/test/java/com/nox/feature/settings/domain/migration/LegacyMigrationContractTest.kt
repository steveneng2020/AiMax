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
        // 技能、插件、记忆、提示词、工作区项目都在 files 下，由 FILES_KEEP 逐项搬，
        // 不能把整个 files 塞进 COPY_DIRS：里面还有 rootfs*（20+ GB 的容器系统）。
        assertTrue("files" !in dirs)
        assertTrue("nox" in LegacyMigrationContract.FILES_KEEP)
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
        // files 不能整体替换：里面有新包自己的容器 rootfs，搬走会导致容器消失。
        assertTrue("files" !in stale)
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

    @Test
    fun filesKeepExcludesContainerRootfs() {
        // rootfs* 是容器系统（可达 20+ GB），必须靠开关单独处理，不能混在 files 里整搬。
        assertTrue(LegacyMigrationContract.FILES_KEEP.none { it.startsWith("rootfs") })
        assertTrue("nox" in LegacyMigrationContract.FILES_KEEP)
        assertTrue("projects" in LegacyMigrationContract.FILES_KEEP)
    }

    @Test
    fun copyDirsDoNotContainFiles() {
        // files 由 FILES_KEEP 逐项挑选，混进 COPY_DIRS 会把整个容器一起搬走。
        assertTrue("files" !in LegacyMigrationContract.COPY_DIRS)
    }





    @Test
    fun migrationPhasesRunInSafeOrder() {
        // 复制必须发生在改动目标之前；否则中途失败会留下半新半旧的数据目录。
        val order = LegacyMigrationContract.Phase.entries
        assertTrue(
            "Stage 必须在 Swap 之前",
            order.indexOf(LegacyMigrationContract.Phase.Stage) <
                order.indexOf(LegacyMigrationContract.Phase.Swap)
        )
        assertTrue(
            "Swap 必须在 Own 之前",
            order.indexOf(LegacyMigrationContract.Phase.Swap) <
                order.indexOf(LegacyMigrationContract.Phase.Own)
        )
    }

    @Test
    fun requiredScriptMarkersCoverEveryPhase() {
        // 每个阶段标记都要有，缺一个说明生成脚本被改漏了。
        assertEquals(
            LegacyMigrationContract.Phase.entries.size,
            LegacyMigrationContract.REQUIRED_MARKERS.size
        )
        assertTrue("stage" in LegacyMigrationContract.REQUIRED_MARKERS.joinToString())
        assertTrue("swap" in LegacyMigrationContract.REQUIRED_MARKERS.joinToString())
    }

    @Test
    fun staleDirsMustNotContainFiles() {
        // files 里装着新包自己的容器 rootfs。把它放进 STALE_DIRS 会被整体搬进备份，
        // 迁移后容器直接消失——这是设计上必须排除的项。
        assertTrue(
            "STALE_DIRS 不能包含 files",
            "files" !in LegacyMigrationContract.STALE_DIRS
        )
        // 但 files 下的应用数据仍要迁移，靠 FILES_KEEP 逐项处理。
        assertTrue("nox" in LegacyMigrationContract.FILES_KEEP)
    }

    @Test
    fun staleDirsCoverReplacedAppData() {
        // 会话库、设置、no_backup 必须被替换，否则新旧数据会混在一起。
        listOf("databases", "shared_prefs", "no_backup").forEach {
            assertTrue("STALE_DIRS 应包含 $it", it in LegacyMigrationContract.STALE_DIRS)
        }
    }

    @Test
    fun staleDirsCoverEveryCopiedDir() {
        // 2026-12-02：COPY_DIRS 里的 app_webview / app_textures 不在 STALE_DIRS 里，
        // 白复制几百 MB 后被 `rm -rf $STAGE` 直接扔掉。两个列表必须一致。
        val copied = LegacyMigrationContract.COPY_DIRS.toSet()
        val stale = LegacyMigrationContract.STALE_DIRS.toSet()
        assertEquals(
            "COPY_DIRS 与 STALE_DIRS 必须相同，否则复制完的目录会被丢掉",
            copied, stale
        )
    }

    @Test
    fun workDirRenameIsOffByDefault() {
        // 2026-12-02 事故：默认改名，`mv` 之后旧包 com.aigo 启动即崩、再也打不开。
        // 默认必须是 false，且在 migrate() 签名里作为默认值使用。
        assertEquals(false, LegacyMigrationContract.WORK_DIR_RENAME_DEFAULT)
    }

    @Test
    fun statusFileLivesInAppFilesDir() {
        // 不能写 /data/local/tmp：那里的 SELinux 标签是 shell_data_file，
        // untrusted_app 域读不到，收尾会永远报「未找到状态文件」。
        assertEquals("legacy-migration.status", LegacyMigrationContract.STATUS_FILE_NAME)
        assertTrue(
            "状态文件名不能带路径分隔符（要落在 filesDir 下）",
            !LegacyMigrationContract.STATUS_FILE_NAME.contains('/')
        )
    }
}
