package com.nox.feature.settings.domain.migration

import android.content.Context
import android.util.Log
import java.io.File

/**
 * 启动最早期的数据目录自愈（不依赖 root）。
 *
 * ## 为什么需要它
 *
 * 2026-12-02 实测事故：迁移把旧包 `com.aigo` 的 `files` 目录用 `cp -a` 复制到
 * `com.aimax`，**`cp -a` 保留源文件属主**。新包 uid 10664、旧包 10696，
 * 于是新包读不了自己目录里的文件，启动即崩：
 *
 * ```
 * java.io.FileNotFoundException: /data/user/0/com.aimax/files/datastore/
 *   general_prefs.preferences_pb: open failed: EACCES (Permission denied)
 * ```
 *
 * ## 为什么不能靠 su
 *
 * `com.aimax` 是新装包，root 管理器里没有它的授权记录。它的崩溃发生在
 * su 授权弹框**之前**，所以「请求 root 再 chown」这条路救不了场——
 * 2026-12-02 vc221/vc222 两次实测均如此。
 *
 * ## 为什么不能就地 chown
 *
 * 应用进程没有 CAP_CHOWN，改不了属主。能做的只有：
 * 把读得到的内容**复制成自己的副本**（新文件属主天然是本进程）再原地替换。
 *
 * ## 安全边界（重要）
 *
 * **只处理 `files/datastore`。绝不碰 `files/nox`。**
 *
 * datastore 里只有偏好设置，丢了就是恢复默认值；而 `files/nox` 装着用户的
 * 技能、插件、记忆、提示词（实测 89 MB），一旦被「重建为空目录」等于把用户数据
 * 全删了。所以 nox 只做**检测与告警**，不做任何破坏性动作。
 * 真正的修复方式是「清掉新包数据、用修好的迁移重跑」。
 */
internal object MigrationBootstrap {

    private const val TAG = "MigrationBootstrap"

    /** 允许重建的目录：只有偏好设置，价值低、丢得起。 */
    private val REBUILDABLE = listOf("datastore")

    /** 只检测不动的目录：用户数据，绝不能重建。 */
    private val REPORT_ONLY = listOf("nox", "projects", "terminal_fonts", "plugin-index-cache")

    /**
     * 在 `attachBaseContext` 最早期调用。幂等。
     *
     * @return 是否真的做了修复（用于日志与测试断言）。
     */
    fun repair(base: Context): Boolean {
        var repaired = false
        REBUILDABLE.forEach { name ->
            val dir = File(base.filesDir, name)
            if (!dir.exists()) return@forEach
            val bad = unreadableFiles(dir)
            if (bad.isEmpty()) return@forEach
            Log.w(TAG, "$name 下有 ${bad.size} 个文件不可读，首个：${bad.first().absolutePath}")
            if (replaceUnreadableTree(dir)) {
                repaired = true
                Log.i(TAG, "已重建 ${dir.absolutePath}（偏好设置恢复默认值）")
            } else {
                Log.e(TAG, "重建 ${dir.absolutePath} 失败")
            }
        }
        REPORT_ONLY.forEach { name ->
            val dir = File(base.filesDir, name)
            if (!dir.exists()) return@forEach
            val bad = unreadableFiles(dir)
            if (bad.isNotEmpty()) {
                // 只告警，绝不删除：这是用户数据，价值远高于「能不能启动」。
                Log.e(
                    TAG,
                    "$name 下有 ${bad.size} 个文件不可读，需要清空新包数据后用修好的迁移重跑，" +
                        "首例：${bad.first().absolutePath}"
                )
            }
        }
        return repaired
    }

    /**
     * 找出真正读不到的文件（最多看 32 个，够判断了）。
     *
     * 为什么要「真的 open 一下」而不是只看目录 `canRead()`：
     * 目录可能属主正确、但里面的文件属主是旧包，此时 `list()` 正常、
     * 只有打开文件才 EACCES。只看目录会漏判——这正是 vc222 没生效的原因之一。
     */
    private fun unreadableFiles(dir: File): List<File> {
        val bad = mutableListOf<File>()
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        var visited = 0
        while (stack.isNotEmpty() && visited < 32) {
            val current = stack.removeLast()
            val children = current.listFiles()
            if (children == null) {
                // 目录本身都列不出来，直接算作不可用。
                bad += current
                continue
            }
            for (child in children) {
                visited++
                if (visited > 32) break
                if (child.isDirectory) {
                    stack.addLast(child)
                } else if (!canOpenForRead(child)) {
                    bad += child
                }
            }
        }
        return bad
    }

    private fun canOpenForRead(file: File): Boolean = runCatching {
        file.inputStream().use { it.read() }
        true
    }.getOrDefault(false)

    /**
     * 把 [target] 整棵树「复制成自己的副本再原地替换」。
     *
     * 步骤（每步可中止，且不破坏现场）：
     * 1. 同一父目录下建临时目录，保证 rename 是同文件系统；
     * 2. 逐文件读出内容写进新目录（读得到才写，读不到跳过）；
     * 3. 原目录改名为 `.stale-<pid>`（不删，留作回滚）；
     * 4. 新目录改名为原名；
     * 5. 成功后才删 stale。
     */
    private fun replaceUnreadableTree(target: File): Boolean {
        val parent = target.parentFile ?: return false
        val suffix = ".rebuild-${android.os.Process.myPid()}"
        val staging = File(parent, ".${target.name}$suffix")
        val stale = File(parent, ".${target.name}.stale-$suffix")
        return runCatching {
            if (staging.exists()) staging.deleteRecursively()
            if (!staging.mkdirs()) return false
            copyReadable(target, staging)
            if (stale.exists()) stale.deleteRecursively()
            if (!target.renameTo(stale)) return false
            if (!staging.renameTo(target)) {
                stale.renameTo(target)
                return false
            }
            stale.deleteRecursively()
            true
        }.getOrElse { error ->
            Log.w(TAG, "重建 ${target.absolutePath} 异常", error)
            runCatching { staging.deleteRecursively() }
            false
        }
    }

    /** 递归复制：能读的按字节复制，读不到的跳过（它本来也读不了）。 */
    private fun copyReadable(src: File, dst: File) {
        val children = src.listFiles()
        if (children == null) {
            dst.mkdirs()
            return
        }
        if (!dst.exists()) dst.mkdirs()
        for (child in children) {
            val to = File(dst, child.name)
            if (child.isDirectory) {
                copyReadable(child, to)
            } else {
                runCatching {
                    child.inputStream().use { input ->
                        to.outputStream().use { output -> input.copyTo(output) }
                    }
                }.onFailure { Log.w(TAG, "跳过不可读文件：${child.absolutePath}") }
            }
        }
    }
}
