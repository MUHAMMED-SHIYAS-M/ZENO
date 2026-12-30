package com.zeno.assistant.core.control

import com.zeno.assistant.core.common.ActionStatus
import com.zeno.assistant.core.common.ActivityLogItem
import com.zeno.assistant.core.common.AiTier
import com.zeno.assistant.core.common.PendingConfirmation
import com.zeno.assistant.core.common.ToolCallRequest
import com.zeno.assistant.core.common.ToolRiskLevel
import com.zeno.assistant.core.database.ZenoDatabase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

sealed interface OrchestratorOutcome {
    data class Completed(val message: String, val spokenMessage: String, val status: ActionStatus) : OrchestratorOutcome
    data class AwaitingConfirmation(val confirmation: PendingConfirmation) : OrchestratorOutcome
}

class ActionOrchestrator(
    private val registry: ToolRegistry,
    private val database: ZenoDatabase
) {
    private val _pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    val pendingConfirmation: StateFlow<PendingConfirmation?> = _pendingConfirmation.asStateFlow()

    suspend fun handleToolRequest(request: ToolCallRequest, bypassConfirmation: Boolean = false): OrchestratorOutcome {
        val tool = registry.get(request.toolName)
            ?: return OrchestratorOutcome.Completed(
                message = "Unknown tool: ${request.toolName}",
                spokenMessage = "I don't have that tool yet.",
                status = ActionStatus.FAILED
            )

        if (!bypassConfirmation && (tool.riskLevel == ToolRiskLevel.HIGH || tool.riskLevel == ToolRiskLevel.CRITICAL)) {
            val preview = tool.preview(request.args) ?: ToolConfirmationPreview(
                title = "Run ${tool.name}?",
                description = "Arguments: ${request.args}",
                spokenPrompt = "Please confirm this action."
            )
            val pending = PendingConfirmation(
                id = UUID.randomUUID().toString(),
                toolName = tool.name,
                args = request.args,
                riskLevel = tool.riskLevel,
                title = preview.title,
                description = preview.description,
                spokenPrompt = preview.spokenPrompt,
                originTier = request.originTier
            )
            _pendingConfirmation.value = pending
            database.logActivity(
                ActivityLogItem(
                    actionName = tool.name,
                    riskLevel = tool.riskLevel,
                    status = ActionStatus.PENDING_CONFIRMATION,
                    summary = preview.title,
                    aiTier = request.originTier,
                    latencyMs = 0
                )
            )
            return OrchestratorOutcome.AwaitingConfirmation(pending)
        }

        val start = System.currentTimeMillis()
        val result = tool.execute(request.args)
        val elapsed = System.currentTimeMillis() - start

        return when (result) {
            is ToolExecutionResult.Executed -> {
                database.logActivity(
                    ActivityLogItem(
                        actionName = tool.name,
                        riskLevel = tool.riskLevel,
                        status = ActionStatus.SUCCESS,
                        summary = result.message.take(120),
                        aiTier = request.originTier,
                        latencyMs = elapsed
                    )
                )
                OrchestratorOutcome.Completed(result.message, result.spokenMessage, ActionStatus.SUCCESS)
            }
            is ToolExecutionResult.NeedsPermission -> {
                database.logActivity(
                    ActivityLogItem(
                        actionName = tool.name,
                        riskLevel = tool.riskLevel,
                        status = ActionStatus.BLOCKED,
                        summary = result.message,
                        aiTier = request.originTier,
                        latencyMs = elapsed
                    )
                )
                OrchestratorOutcome.Completed(result.message, result.message, ActionStatus.BLOCKED)
            }
            is ToolExecutionResult.Failed -> {
                database.logActivity(
                    ActivityLogItem(
                        actionName = tool.name,
                        riskLevel = tool.riskLevel,
                        status = ActionStatus.FAILED,
                        summary = result.message,
                        aiTier = request.originTier,
                        latencyMs = elapsed
                    )
                )
                OrchestratorOutcome.Completed(result.message, result.message, ActionStatus.FAILED)
            }
        }
    }

    suspend fun confirmPending(): OrchestratorOutcome? {
        val current = _pendingConfirmation.value ?: return null
        _pendingConfirmation.value = null
        return handleToolRequest(
            ToolCallRequest(
                toolName = current.toolName,
                args = current.args,
                originTier = current.originTier
            ),
            bypassConfirmation = true
        )
    }

    suspend fun cancelPending(): String? {
        val current = _pendingConfirmation.value ?: return null
        _pendingConfirmation.value = null
        database.logActivity(
            ActivityLogItem(
                actionName = current.toolName,
                riskLevel = current.riskLevel,
                status = ActionStatus.CANCELLED,
                summary = "Cancelled: ${current.title}",
                aiTier = current.originTier,
                latencyMs = 0
            )
        )
        return "Cancelled ${current.title.removeSuffix("?")}."
    }
}
