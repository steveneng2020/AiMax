package com.nox.feature.agent.domain.tool.todo

import com.nox.core.util.FileLogger
import com.nox.feature.agent.data.local.dao.TodoItemDao
import com.nox.feature.agent.data.local.entity.TodoItemEntity
import com.nox.feature.agent.domain.model.AgentContext
import com.nox.feature.agent.domain.model.TodoStatus
import com.nox.feature.agent.domain.tool.AbstractContextualTool
import com.nox.feature.agent.domain.tool.ParameterType
import com.nox.feature.agent.domain.tool.ToolParameter
import com.nox.feature.agent.domain.tool.ToolCapability
import com.nox.feature.agent.domain.tool.ToolPermissionPolicy
import com.nox.feature.agent.domain.tool.ToolResult
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID
import javax.inject.Inject

/**
 * 管理 AI Agent 当前会话的任务清单（待办列表）。
 *
 * 工具采用快照式接口：每次传入当前完整 items 列表，工具用它替换会话里的待办清单。
 * AI 不需要查询或记忆 todo_id，也不需要区分创建、更新、删除动作。
 */
class TodoTool @Inject constructor(
    private val todoItemDao: TodoItemDao
) : AbstractContextualTool() {

    private companion object {
        const val TAG = "TodoTool"
    }

    override val name = "todo"
    override val description = "用 items 提交会话任务清单的当前完整快照，替换原清单而非增量更新。传空数组清空清单。"

    override val permissionPolicy = ToolPermissionPolicy.AUTO_APPROVE
    override val capabilities = setOf(ToolCapability.MODIFY_TODO_STATE)

    /** items 数组中单个待办项的 JSON Schema */
    private val todoItemSchema: Map<String, Any> = mapOf(
        "type" to "object",
        "properties" to mapOf(
            "subject" to mapOf(
                "type" to "string",
                "description" to "简短的待办标题（祈使句，如「分析项目结构」）"
            ),
            "description" to mapOf(
                "type" to "string",
                "description" to "详细说明（可选）"
            ),
            "status" to mapOf(
                "type" to "string",
                "enum" to listOf("pending", "in_progress", "completed"),
                "description" to "状态，默认 pending。in_progress 表示正在处理，completed 表示已完成。"
            ),
            "priority" to mapOf(
                "type" to "integer",
                "description" to "优先级，0=普通，越大越优先"
            )
        ),
        "required" to listOf("subject")
    )

    override val parameters: Map<String, ToolParameter> = mapOf(
        "items" to ToolParameter(
            name = "items",
            type = ParameterType.ARRAY,
            description = "当前完整待办列表，须包含所有要保留的条目；未列出的条目会被移除。每项为含 subject 的对象，可选 description、status、priority。传空数组清空清单。",
            required = true,
            itemsSchema = todoItemSchema
        )
    )

    override suspend fun executeWithContext(
        args: Map<String, JsonElement>,
        context: AgentContext
    ): ToolResult {
        val sessionId = context.sessionId
            ?: return ToolResult.Error("未关联会话", "NO_SESSION")

        return try {
            replaceTodos(args, sessionId)
        } catch (e: Exception) {
            FileLogger.e(TAG, "todo 工具执行失败: ${e.message}", e)
            ToolResult.Error("待办操作失败：${e.message}")
        }
    }

    private suspend fun replaceTodos(args: Map<String, JsonElement>, sessionId: String): ToolResult {
        val itemElements = args["items"] as? JsonArray
            ?: return ToolResult.Error("缺少必需参数：items", "MISSING_ITEMS")
        val existingBySubject = todoItemDao.getBySessionOnce(sessionId)
            .groupBy { normalizeSubject(it.subject) }
            .mapValues { (_, items) -> items.toMutableList() }
        val now = System.currentTimeMillis()
        val entities = mutableListOf<TodoItemEntity>()

        for ((idx, element) in itemElements.withIndex()) {
            val draft = parseTodoDraft(element, idx) ?: return ToolResult.Error(
                "第 ${idx + 1} 项缺少字符串标题或 subject 字段",
                "INVALID_ITEM"
            )
            val previous = existingBySubject[normalizeSubject(draft.subject)]?.removeFirstOrNull()

            entities.add(TodoItemEntity(
                id = previous?.id ?: UUID.randomUUID().toString(),
                sessionId = sessionId,
                subject = draft.subject,
                description = draft.description,
                status = draft.status.name,
                priority = draft.priority,
                order = idx,
                createdAt = previous?.createdAt ?: now,
                updatedAt = now
            ))
        }

        todoItemDao.deleteBySession(sessionId)
        if (entities.isNotEmpty()) {
            todoItemDao.upsertAll(entities)
        }
        FileLogger.d(TAG, "todo replace: 同步了 ${entities.size} 项待办")

        return listTodos(sessionId)
    }

    private suspend fun listTodos(sessionId: String): ToolResult {
        val items = todoItemDao.getBySessionOnce(sessionId)
        val total = items.size
        val completed = items.count { it.status == "COMPLETED" }
        val open = items.filter { it.status != "COMPLETED" }

        // 待办不闭环的根因不在工具，而在「没人提醒」。
        //
        // 2026-11-29 的观察：任务实际做完了，但清单里还排着几项 pending/in_progress，
        // 收尾时用户看到的是「8/10 完成」亏着两项。当时提示词里只有一句
        // 「多步骤任务用 todo 跟踪并及时更新，完成后清空」，没有任何东西会在
        // 收尾时刻把这件事再提一遍，AI 于是就忘了。
        //
        // 做法：每次调用后把未闭环的具体条目列在返回里，并附一句明确的收尾要求。
        // 这比在 workflow 里强行改状态安全——状态仍由 AI 决定，但它每轮都会看到
        // 「你还有这些没关」而不是靠自己记得。
        val reminder = if (open.isNotEmpty()) {
            buildString {
                append("还有 ").append(open.size).append(" 项未完成：")
                append(open.joinToString("、") { it.subject })
                append("。收尾前必须把每项标为 completed，或确认确实不需要而用空数组清空整张清单；")
                append("不得带着 pending/in_progress 条目结束本轮。")
            }
        } else if (total > 0) {
            "全部 $total 项已完成。如果任务已交付，用 items=[] 清空清单。"
        } else {
            "清单已清空。"
        }

        return ToolResult.Success(JsonObject(mapOf(
            "total" to JsonPrimitive(total),
            "completed" to JsonPrimitive(completed),
            "open" to JsonPrimitive(open.size),
            "reminder" to JsonPrimitive(reminder),
            "items" to JsonArray(
                items.map { entity ->
                    JsonObject(mapOf(
                        "id" to JsonPrimitive(entity.id),
                        "subject" to JsonPrimitive(entity.subject),
                        "description" to JsonPrimitive(entity.description),
                        "status" to JsonPrimitive(entity.status.lowercase()),
                        "priority" to JsonPrimitive(entity.priority),
                        "order" to JsonPrimitive(entity.order)
                    ))
                }
            )
        )))
    }

    private fun parseTodoDraft(element: JsonElement, index: Int): TodoDraft? {
        if (element is JsonPrimitive) {
            val subject = element.contentOrNull?.trim().orEmpty()
            return if (subject.isBlank()) null else TodoDraft(subject = subject)
        }

        val obj = runCatching { element.jsonObject }.getOrNull() ?: return null
        val subject = obj["subject"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (subject.isBlank()) return null

        val status = parseStatus(obj["status"]?.jsonPrimitive?.contentOrNull)
            ?: throw IllegalArgumentException("第 ${index + 1} 项 status 无效")

        return TodoDraft(
            subject = subject,
            description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            status = status,
            priority = obj["priority"]?.jsonPrimitive?.intOrNull ?: 0
        )
    }

    private fun parseStatus(raw: String?): TodoStatus? {
        val normalized = raw
            ?.trim()
            ?.replace("-", "_")
            ?.replace(" ", "_")
            ?.uppercase()
            ?: return TodoStatus.PENDING
        return runCatching { TodoStatus.valueOf(normalized) }.getOrNull()
    }

    private fun normalizeSubject(subject: String): String {
        return subject.trim().lowercase()
    }
}

private data class TodoDraft(
    val subject: String,
    val description: String = "",
    val status: TodoStatus = TodoStatus.PENDING,
    val priority: Int = 0
)
