package com.nox.feature.settings.data.repository

import com.nox.core.security.KeystoreCipher
import com.nox.core.util.FileLogger
import com.nox.feature.agent.data.local.database.AgentDatabase
import com.nox.feature.settings.data.local.dao.AIProviderDao
import com.nox.feature.settings.data.local.entity.AIProviderEntity
import com.nox.feature.settings.domain.model.AIProviderConfig
import com.nox.feature.settings.domain.model.DEFAULT_KEY_WEIGHT
import com.nox.feature.settings.domain.model.KeyRotationStrategy
import com.nox.feature.settings.domain.model.MAX_KEY_NOTE_LENGTH
import com.nox.feature.settings.domain.model.MAX_KEY_WEIGHT
import com.nox.feature.settings.domain.model.ProviderKey
import com.nox.feature.settings.domain.model.ProviderType
import com.nox.feature.settings.domain.model.ProxyType
import com.nox.feature.settings.domain.model.sanitized
import com.nox.feature.settings.domain.repository.AIProviderRepository
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AIProviderRepositoryImpl @Inject constructor(
    private val aiProviderDao: AIProviderDao,
    private val agentDatabase: AgentDatabase
) : AIProviderRepository {

    private companion object {
        const val TAG = "AIProviderRepo"
        private val json = Json { ignoreUnknownKeys = true }

        private fun encodeMap(map: Map<String, String>): String =
            if (map.isEmpty()) "" else json.encodeToString(map)

        private fun decodeMap(raw: String): Map<String, String> =
            if (raw.isBlank()) emptyMap()
            else runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())

        /**
         * 解析多 Key 存储串：每行 `值|权重|备注`。
         *
         * 兼容三种历史格式：
         *  - `值`              最早期，无权重无备注
         *  - `值|权重`          加权重时
         *  - `值|权重|备注`      本轮新增
         *
         * 备注放最后一段，因为它可能含 `|`（用户手写的备注什么都可能出现），
         * 而权重必须是数字。所以按 `|` 分成三段：首段=值，中段=权重，
         * 剩下的全部拼回备注。不能用 lastIndexOf：那段代码假设末尾是权重，
         * 加入备注后会直接把备注当权重解析。
         */
        private fun parseProviderKeys(raw: String): List<ProviderKey> =
            raw.split("\n").mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) return@mapNotNull null
                val parts = trimmed.split("|", limit = 3)
                val value = parts[0].trim()
                if (value.isEmpty()) return@mapNotNull null
                if (parts.size == 1) return@mapNotNull ProviderKey(value)
                val weight = parts[1].trim().toIntOrNull() ?: DEFAULT_KEY_WEIGHT
                val note = if (parts.size >= 3) {
                    parts[2].trim().take(MAX_KEY_NOTE_LENGTH)
                } else {
                    ""
                }
                ProviderKey(value, weight.coerceIn(0, MAX_KEY_WEIGHT), note = note)
            }

        /** 序列化多 Key：备注为空时不写第三段，保持与旧版存储完全一致的形状。 */
        internal fun encodeProviderKeys(keys: List<ProviderKey>): String =
            keys.joinToString("\n") { key ->
                val note = key.note.take(MAX_KEY_NOTE_LENGTH)
                if (note.isEmpty()) "${key.value}|${key.weight}" else "${key.value}|${key.weight}|$note"
            }
    }

    override fun getAllProviders(): Flow<List<AIProviderConfig>> {
        return aiProviderDao.getAllProviders().map { entities ->
            entities.map { it.toDomainModel() }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun getProviderById(id: String): AIProviderConfig? = withContext(Dispatchers.IO) {
        aiProviderDao.getProviderById(id)?.toDomainModel()
    }

    /**
     * 保存提供商。排序值以数据库当前值为准（重排可能异步持久化，UI 传入的
     * sortOrder 可能陈旧，直接使用会撤销刚完成的排序）；新提供商取最大排序 +1。
     */
    override suspend fun saveProvider(provider: AIProviderConfig): Unit = withContext(Dispatchers.IO) {
        agentDatabase.withTransaction {
            val current = aiProviderDao.getProviderById(provider.id)
            val sortOrder = current?.sortOrder ?: (aiProviderDao.getMaxSortOrder() + 1)
            FileLogger.i(TAG, "保存提供商 id=${provider.id} name=${provider.name} sortOrder=$sortOrder")
            aiProviderDao.insertProvider(provider.copy(sortOrder = sortOrder).sanitized().toEntity())
        }
    }

    /**
     * 按传入顺序重排提供商。只写 id + sortOrder 两列，
     * 避免整行 REPLACE 覆盖并发修改的其它字段（如 apiKey/模型列表）。
     */
    override suspend fun reorderProviders(providers: List<AIProviderConfig>) {
        FileLogger.d(TAG, "重排提供商 共 ${providers.size} 个")
        agentDatabase.withTransaction {
            providers.forEachIndexed { index, p -> aiProviderDao.updateSortOrder(p.id, index) }
        }
    }

    override suspend fun deleteProvider(id: String) {
        FileLogger.i(TAG, "删除提供商 id=$id")
        aiProviderDao.deleteProvider(id)
    }

    /** 批量删除：单事务提交，任一条失败整体回滚，避免删一半留下脏列表。 */
    override suspend fun deleteProviders(ids: Collection<String>): Unit = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        FileLogger.i(TAG, "批量删除提供商 ${ids.size} 个: ${ids.joinToString()}")
        agentDatabase.withTransaction { aiProviderDao.deleteProviders(ids) }
    }

    override suspend fun setProvidersEnabled(ids: Collection<String>, isEnabled: Boolean): Unit = withContext(Dispatchers.IO) {
        if (ids.isEmpty()) return@withContext
        FileLogger.i(TAG, "批量设置提供商状态 ${ids.size} 个 isEnabled=$isEnabled")
        agentDatabase.withTransaction { aiProviderDao.setProvidersEnabled(ids, isEnabled) }
    }

    override suspend fun setSelectedModel(id: String, model: String) {
        FileLogger.i(TAG, "切换模型 provider=$id model=$model")
        aiProviderDao.setSelectedModel(id, model)
    }

    override suspend fun updateModels(id: String, models: List<String>) {
        FileLogger.d(TAG, "更新模型列表 provider=$id 共 ${models.size} 个")
        aiProviderDao.setModels(id, models.joinToString("\n"))
    }

    override suspend fun setProviderEnabled(id: String, isEnabled: Boolean) {
        FileLogger.i(TAG, "设置提供商状态 provider=$id isEnabled=$isEnabled")
        aiProviderDao.setProviderEnabled(id, isEnabled)
    }

    private fun AIProviderEntity.toDomainModel(): AIProviderConfig {
        val modelList = models.split("\n").map { it.substringBefore('|').trim() }.filter { it.isNotEmpty() }
        return AIProviderConfig(
            id = id,
            name = name,
            type = try { ProviderType.valueOf(type) } catch (e: Exception) { ProviderType.OPENAI },
            apiKey = KeystoreCipher.decryptString(apiKey),
            multiKeyEnabled = multiKeyEnabled,
            apiKeys = parseProviderKeys(KeystoreCipher.decryptString(apiKeys)),
            keyRotationStrategy = runCatching { KeyRotationStrategy.valueOf(keyRotationStrategy) }
                .getOrDefault(KeyRotationStrategy.SEQUENTIAL),
            keyFailoverThreshold = keyFailoverThreshold,
            keyCooldownMinutes = keyCooldownMinutes,
            keySwitchStatusCodes = keySwitchStatusCodes
                .split(",").mapNotNull { it.trim().toIntOrNull() }.distinct(),
            baseUrl = baseUrl,
            defaultModel = defaultModel,
            models = modelList,
            selectedModel = selectedModel.ifBlank { defaultModel },
            isEnabled = isEnabled,
            useFullUrl = useFullUrl,
            useResponseApi = useResponseApi,
            useResponseWebSocket = useResponseWebSocket,
            anthropicCacheBreakpoints = anthropicCacheBreakpoints,
            openaiChatCacheKey = openaiChatCacheKey,
            dashboardScriptPath = dashboardScriptPath,
            dashboardRefreshInterval = dashboardRefreshInterval,
            sortOrder = sortOrder,
            proxyEnabled = proxyEnabled,
            proxyType = runCatching { ProxyType.valueOf(proxyType) }.getOrDefault(ProxyType.HTTP),
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            proxyUsername = proxyUsername,
            proxyPassword = KeystoreCipher.decryptString(proxyPassword),
            customHeaders = decodeMap(KeystoreCipher.decryptString(customHeaders)),
            scriptParams = decodeMap(KeystoreCipher.decryptString(scriptParams))
        ).sanitized()
    }

    private fun AIProviderConfig.toEntity(): AIProviderEntity {
        return AIProviderEntity(
            id = id,
            name = name,
            type = type.name,
            apiKey = KeystoreCipher.encryptString(apiKey),
            multiKeyEnabled = multiKeyEnabled,
            apiKeys = KeystoreCipher.encryptString(encodeProviderKeys(apiKeys)),
            keyRotationStrategy = keyRotationStrategy.name,
            keyFailoverThreshold = keyFailoverThreshold,
            keyCooldownMinutes = keyCooldownMinutes,
            keySwitchStatusCodes = keySwitchStatusCodes.joinToString(","),
            baseUrl = baseUrl,
            useFullUrl = useFullUrl,
            defaultModel = defaultModel,
            models = models.joinToString("\n"),
            selectedModel = selectedModel,
            isEnabled = isEnabled,
            useResponseApi = useResponseApi,
            useResponseWebSocket = useResponseWebSocket,
            anthropicCacheBreakpoints = anthropicCacheBreakpoints,
            openaiChatCacheKey = openaiChatCacheKey,
            dashboardScriptPath = dashboardScriptPath,
            dashboardRefreshInterval = dashboardRefreshInterval,
            sortOrder = sortOrder,
            proxyEnabled = proxyEnabled,
            proxyType = proxyType.name,
            proxyHost = proxyHost,
            proxyPort = proxyPort,
            proxyUsername = proxyUsername,
            proxyPassword = KeystoreCipher.encryptString(proxyPassword),
            customHeaders = KeystoreCipher.encryptString(encodeMap(customHeaders)),
            scriptParams = KeystoreCipher.encryptString(encodeMap(scriptParams))
        )
    }
}
