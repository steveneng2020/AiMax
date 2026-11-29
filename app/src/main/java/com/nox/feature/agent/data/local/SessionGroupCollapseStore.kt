package com.nox.feature.agent.data.local

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 会话抽屉里「哪些分组被折叠」的持久化存储。
 *
 * 为什么不用 rememberSaveable：它只活在 `savedInstanceState` 里，能扛住旋转屏幕与系统
 * 回收进程，但用户**主动关掉 App 再打开**就回到全部展开——而折叠状态恰恰是使用者
 * 整理完会话列表后的结果，重启就丢等于没记住。
 *
 * 存的是 groupKey（`pinned` / `today` / `last7` / `last30` / `earlier`）而不是下标：
 * 会话增加或删除会让分组数量、顺序变化，用下标保存会错位到另一组，展开收起全乱。
 */
@Singleton
class SessionGroupCollapseStore @Inject constructor(
    @param:ApplicationContext private val context: Context
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 读已折叠的分组 key 集合；从未保存过时返回空集（全部展开）。 */
    fun collapsed(): Set<String> =
        prefs.getStringSet(KEY_COLLAPSED, emptySet())
            ?.toSet() // getStringSet 返回的集合不能直接改，拷一份
            ?: emptySet()

    /** 保存折叠状态。空集合也要写（用户可能把所有组都展开了）。 */
    fun save(collapsed: Set<String>) {
        prefs.edit().putStringSet(KEY_COLLAPSED, collapsed.toSet()).apply()
    }

    private companion object {
        const val PREFS_NAME = "session_group_collapse"
        const val KEY_COLLAPSED = "collapsed_groups"
    }
}
