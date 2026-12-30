package com.zeno.assistant.core.control

class ToolRegistry(tools: List<ZenoTool>) {
    private val map = tools.associateBy { it.name }

    fun get(name: String): ZenoTool? = map[name]
    fun all(): List<ZenoTool> = map.values.toList()
}
