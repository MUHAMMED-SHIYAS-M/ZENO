package com.zeno.assistant.core.control

import com.zeno.assistant.core.common.ToolRiskLevel

data class ToolParamSpec(
    val name: String,
    val type: String, // "STRING", "INTEGER", "BOOLEAN"
    val description: String,
    val required: Boolean = false
)

sealed interface ToolExecutionResult {
    data class Executed(val message: String, val spokenMessage: String = message) : ToolExecutionResult
    data class NeedsPermission(val message: String, val permissionHint: String) : ToolExecutionResult
    data class Failed(val message: String) : ToolExecutionResult
}

data class ToolConfirmationPreview(
    val title: String,
    val description: String,
    val spokenPrompt: String
)

interface ZenoTool {
    val name: String
    val description: String
    val riskLevel: ToolRiskLevel
    val params: List<ToolParamSpec>

    suspend fun preview(args: Map<String, String>): ToolConfirmationPreview? = null
    suspend fun execute(args: Map<String, String>): ToolExecutionResult
}
