package com.nox.feature.agent.domain.tool

import java.util.Collections
import javax.inject.Singleton

@Singleton
class ToolRegistry(
    private val rootEnabled: () -> Boolean = { false }
) {
    // LinkedHashMap 保留注册顺序（内置工具固定顺序 + MCP 动态追加），避免工具增删后
    // 前缀顺序漂移打断隐式前缀缓存；synchronizedMap 保证并发注册/读取安全。
    private val tools = Collections.synchronizedMap(LinkedHashMap<String, AgentTool>())

    fun register(name: String, tool: AgentTool) {
        tools[name] = tool
    }

    fun getTool(name: String): AgentTool? {
        val tool = tools[name] ?: return null
        if (tool.name == ROOT_TOOL_NAME && !rootEnabled()) return null
        return tool
    }

    fun unregister(name: String) {
        tools.remove(name)
    }

    fun getToolNames(): Set<String> = synchronized(tools) {
        tools.filterValues { tool -> tool.name != ROOT_TOOL_NAME || rootEnabled() }.keys.toCollection(linkedSetOf())
    }

    /**
     * 返回可用工具列表。PLAN 模式下仍返回全部工具定义（让 AI 知道这些工具存在，可在计划中引用），
     * 写操作工具由 [com.nox.feature.agent.domain.permission.ToolPermissionPolicyEngine] 在运行时拦截并返回 PLAN_MODE_REJECTED。
     */
    fun getAvailableTools(excludedNames: Set<String> = emptySet()): List<AgentTool> {
        synchronized(tools) {
            return tools.values.filter { tool ->
                tool.name !in excludedNames && (tool.name != ROOT_TOOL_NAME || rootEnabled())
            }
        }
    }

    fun hasTool(name: String): Boolean {
        val tool = tools[name] ?: return false
        return tool.name != ROOT_TOOL_NAME || rootEnabled()
    }

    private companion object {
        const val ROOT_TOOL_NAME = "Root"
    }
}
