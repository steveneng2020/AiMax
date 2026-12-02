package com.nox.feature.settings.domain.migration

/**
 * 旧包（改名前的 `com.aigo`）到新包（`com.aimax`）的一次性数据迁移。
 *
 * 为什么要它：改名时 `applicationId` 变了，Android 把新包当成另一个应用，旧的
 * `/data/user/0/com.aigo/` 不会自动被新包看到。用户在旧包里积累的会话、供应商、
 * 插件、技能、记忆、工作区与全部设置都在那里，不迁就成了空应用。
 *
 * 边界：
 * - 只复制数据目录，不复制 `cache/`、`code_cache/`、`lib/`、`app_*` 等系统托管目录。
 * - 复制前先把新包已生成的空数据挪到一边，避免「新旧混在一起」的半成品状态。
 * - 迁移依赖宿主 root（旧包目录属于别的 uid，普通应用读不到）。没有 root 就明确拒绝，
 *   不做「部分迁移」——半成品比没迁更难排查。
 */
object LegacyMigrationContract {
    /** 改名前的包名。旧的安装包、旧的数据目录都用它。 */
    const val LEGACY_PACKAGE = "com.aigo"

    /** 旧包数据根目录（root 视角）。 */
    const val LEGACY_DATA_DIR = "/data/user/0/com.aigo"

    /** 旧版本的宿主工作目录，迁移时整体改名为 [LEGACY_WORK_DIR_TARGET]。 */
    const val LEGACY_WORK_DIR = "/storage/emulated/0/Download/AiGo/AiGo开发"

    /** 改名后的工作目录。父目录 `AiGo` 保持不变，以便同处放其他项目。 */
    const val LEGACY_WORK_DIR_TARGET = "/storage/emulated/0/Download/AiGo/AiMax开发"

    /**
     * 迁移时是否默认改工作目录名。**默认 false**。
     *
     * 2026-12-02 事故：默认 true，迁移脚本 `mv` 了工作目录，旧包 `com.aigo`
     * 启动就崩、之后再打不开。旧包还装着的时候，它的所有路径配置都指向原名，
     * 改名等于把它的地基抽掉。真正想改名应该等旧包卸载之后单独做。
     */
    const val WORK_DIR_RENAME_DEFAULT = false

    /** 迁移状态文件名（落在新包 filesDir 下）。
     *
     * 不能放 `/data/local/tmp`：那里属 `shell_data_file`，`untrusted_app` 域读不到，
     * 收尾逻辑会永远走「未找到状态文件」分支，路径重写从来没执行过。
     */
    const val STATUS_FILE_NAME = "legacy-migration.status"

    /**
     * 用户可能的工作目录候选。各人布局不同，不能假定只有一种。
     * 迁移页会逐个探测存在哪些，用户也可以手填目录。
     */
    val WORK_DIR_CANDIDATES = listOf(
        "/storage/emulated/0/Download/AiGo/AiGo开发",
        "/storage/emulated/0/Download/AiMax/AiMax开发",
        "/storage/emulated/0/Download/AiGo",
        "/storage/emulated/0/Download/AiMax",
    )

    /**
     * 需要整目录复制的项（相对数据根）。
     *
     * `files` 单独处理：里面装着 `rootfs*`（整个容器系统，可达 25 GB），
     * 全盘复制会把迁移变成一个几十 GB 的复制任务。
     */
    val COPY_DIRS = listOf(
        "databases",
        "shared_prefs",
        "no_backup",
        "app_webview",
        "app_textures",
    )

    /** `files` 下需要复制的子项：真正的应用数据都在这里。 */
    val FILES_KEEP = listOf(
        "nox",
        "projects",
        "datastore",
        "terminal_fonts",
        "plugin-index-cache",
        "plugin-registry.json",
    )

    /**
     * 容器 rootfs 前缀。默认不搬：新包首启会自建一份，
     * 需要保留旧开发环境时在迁移页勾选。
     */
    const val ROOTFS_PREFIX = "rootfs"

    /**
     * 迁移前从新包目录移走的项：这些是新包首启生成的空数据，留着会和旧数据混在一起。
     * 只移不删，失败时还能退回。
     */
    /**
     * 迁移时整体替换的项（相对数据根）。
     *
     * **不包含 `files`**：新包的 `files/` 里装着它自己的容器 rootfs，
     * 整体搬走会导致迁移后容器消失。`files` 由 [FILES_KEEP] 逐项合并处理。
     */
    val STALE_DIRS = listOf(
        "databases",
        "shared_prefs",
        "no_backup",
        // 这两个在 COPY_DIRS 里复制了却不进 STALE_DIRS，会被 `rm -rf $STAGE`
        // 直接扔掉（白复制几百 MB，WebView 登录态丢失）。两边必须一致。
        "app_webview",
        "app_textures",
    )

    /** 迁移结果状态。 */
    enum class Stage { Idle, Checking, Ready, Running, Verifying, Done, Failed }

    /** 检查阶段拿到的旧包信息。 */
    data class LegacySnapshot(
        val packageName: String = LEGACY_PACKAGE,
        val installed: Boolean = false,
        /** 旧包是否仍装在设备上（`pm list packages` 有没有它）。 */
        val legacyPackageInstalled: Boolean = false,
        /**
         * 上一轮迁移把工作目录改走了、而旧包还装着——旧包此刻启动必崩。
         * 界面据此显示「撤销改名」按钮，收尾逻辑据此自动修回。
         */
        val needsWorkDirRepair: Boolean = false,
        val versionName: String? = null,
        val versionCode: Long = 0L,
        val dataBytes: Long = 0L,
        val databaseBytes: Long = 0L,
        val sessionCount: Int = -1,
        val providerCount: Int = -1,
        val workDirExists: Boolean = false,
        val workDirTargetExists: Boolean = false,
        /** 旧包 schema 版本；读不到时为 -1（迁移前会用新包 schema 对比）。 */
        val schemaVersion: Int = -1,
        /** 选中能看见旧包目录的 root 执行通道。 */
        val channel: String = "",
        /** 各通道探测结果，失败时直接展示，避免用户只能看到「未检测到」。 */
        val diagnostics: List<String> = emptyList(),
        /** 探测到的旧工作目录（多个候选里实际存在的）；空表示都没找到。 */
        val foundWorkDirs: List<String> = emptyList(),
        /** 各项体积（KB），用于判断哪些该跳。 */
        val sizeBreakdown: Map<String, Long> = emptyMap(),
        /** 目标分区可用字节。 */
        val targetFreeBytes: Long = 0L,
        /** 跳过可重建大目录后的预计迁移体积。 */
        val estimatedCopyBytes: Long = 0L,
    )

    /** 迁移后逐项核对的结果。 */
    data class VerifyReport(
        val sessions: Int = 0,
        val providers: Int = 0,
        val plugins: Int = 0,
        val skills: Int = 0,
        /** 迁移后的库 schema；首次启动由 Room 升到当前版本。 */
        val schemaVersion: Int = -1,
        /** 旧工作目录改名结果：renamed / skipped / missing / none。 */
        val workDirAction: String = "none",
        val problems: List<String> = emptyList(),
    ) {
        val ok: Boolean get() = problems.isEmpty()
    }

    /**
     * 迁移脚本的阶段顺序，生成脚本与测试共用同一份定义。
     *
     * 顺序的意义：
     * - `stage` 先把旧数据复制到暂存区，失败时目标仍是完整的；
     * - `swap` 才动目标，且先把将被替换的项移入备份；
     * - `own` 改属主；`workdir` 改工作目录名；`stat` 写状态；`restart` 停本包。
     *
     * 之前把 copy 直接写成「复制到目标」，中途失败会留下半新半旧的数据目录；
     * 用枚举固定顺序，改脚本时不可能再把 swap 提到 stage 前面。
     */
    enum class Phase { Stop, Stage, Swap, Own, WorkDir, Stat, Restart }

    /** 脚本里必须出现的阶段标记，供测试断言生成结果。 */
    val REQUIRED_MARKERS = listOf(
        "step stop",
        "step stage",
        "step swap",
        "step own",
        "step workdir",
        "step stat",
        "step restart",
    )
}
