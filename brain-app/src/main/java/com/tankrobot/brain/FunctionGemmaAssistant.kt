package com.tankrobot.brain

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.OpenApiTool
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.tool
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/** FunctionGemma wrapper. Tool calls are manual and pass through an explicit allowlist. */
class FunctionGemmaAssistant(context: Context, private val execute: (String, JSONObject) -> JSONObject) : AutoCloseable {
    private val modelFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "models/functiongemma-270m.litertlm")
    private val cacheDir = File(context.cacheDir, "litertlm-functiongemma").apply { mkdirs() }
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var engine: Engine? = null
    @Volatile private var conversation: Conversation? = null
    @Volatile private var state = "Model not loaded"

    private val toolSpec = object : OpenApiTool {
        override fun getToolDescriptionJsonString(): String = """
            {
              "name":"tank_robot_tools",
              "description":"Read-only robot status and supervised helper actions. Never operate motor PWM.",
              "parameters":{"type":"object","properties":{
                "action":{"type":"string","enum":["get_robot_status","draft_warning","request_return_home","pause_autonomy"]},
                "text":{"type":"string"}
              },"required":["action"]}
            }
        """.trimIndent()
        override fun execute(paramsJsonString: String): String = "{\"ok\":false,\"reason\":\"Manual approval required\"}"
    }

    fun load(callback: (Boolean, String) -> Unit) {
        worker.execute {
            try {
                check(modelFile.exists() && modelFile.length() > 10_000_000L) { "Copy functiongemma-270m.litertlm into ${modelFile.parent}" }
                closeModels()
                // Prefer the Adreno-backed GPU path when LiteRT-LM supports this device/model;
                // safely fall back to CPU/XNNPACK if the vendor driver or converted model rejects it.
                var localEngine: Engine? = null
                var backendLabel = "GPU"
                try {
                    localEngine = Engine(EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = Backend.GPU(),
                        cacheDir = cacheDir.absolutePath
                    ))
                    localEngine.initialize()
                } catch (gpuError: Throwable) {
                    try { localEngine?.close() } catch (_: Exception) { }
                    backendLabel = "CPU fallback (GPU unavailable: ${gpuError.message ?: "unsupported"})"
                    localEngine = Engine(EngineConfig(
                        modelPath = modelFile.absolutePath,
                        backend = Backend.CPU(),
                        cacheDir = cacheDir.absolutePath
                    ))
                    localEngine.initialize()
                }
                val activeEngine = localEngine ?: throw IllegalStateException("LiteRT-LM engine did not initialize")
                val localConversation = activeEngine.createConversation(
                    ConversationConfig(
                        systemInstruction = Contents.of(
                            "You are TankRobot's onboard assistant. Use only the registered tool tank_robot_tools " +
                            "for status, warning drafts, route guidance requests, or autonomy pause. Never invent " +
                            "sensor readings. Never request direct motor control, PWM, GPIO, arming, or E-stop reset. " +
                            "A warning draft requires explicit human approval. Return-home is visual guidance only " +
                            "and must never directly move the robot. Explain uncertainty."
                        ),
                        tools = listOf(tool(toolSpec)),
                        automaticToolCalling = false
                    )
                )
                engine = activeEngine
                conversation = localConversation
                state = "FunctionGemma loaded ($backendLabel)"
                callback(true, state)
            } catch (e: Exception) {
                state = "FunctionGemma unavailable: ${e.message}"
                callback(false, state)
            }
        }
    }

    fun ask(text: String, callback: (String) -> Unit) {
        val prompt = text.trim().take(1500)
        if (prompt.isBlank()) { callback("Enter a prompt first."); return }
        worker.execute {
            try {
                val chat = conversation ?: throw IllegalStateException("Load FunctionGemma first")
                val response = chat.sendMessage(prompt)
                if (response.toolCalls.isEmpty()) {
                    callback(response.toString().ifBlank { "Model returned an empty response." })
                    return@execute
                }
                val toolResponses = mutableListOf<Content.ToolResponse>()
                for (call in response.toolCalls) {
                    val args = try { JSONObject(call.arguments) } catch (_: Exception) { JSONObject() }
                    val toolResult = if (call.name == "tank_robot_tools") {
                        val action = args.optString("action")
                        when (action) {
                            "get_robot_status", "draft_warning", "request_return_home", "pause_autonomy" -> execute(action, args)
                            else -> JSONObject().put("ok", false).put("reason", "Action is not allowlisted")
                        }
                    } else JSONObject().put("ok", false).put("reason", "Unknown tool")
                    toolResponses += Content.ToolResponse(call.name, toolResult.toString())
                }
                val final = chat.sendMessage(Message.tool(Contents.of(toolResponses)))
                callback(final.toString().ifBlank { "Model returned an empty response." })
            } catch (e: Exception) {
                callback("FunctionGemma error: ${e.message}")
            }
        }
    }

    fun status(): String = state
    private fun closeModels() { try { conversation?.close() } catch (_: Exception) { }; conversation = null; try { engine?.close() } catch (_: Exception) { }; engine = null }
    override fun close() { worker.execute { closeModels() }; worker.shutdown() }
}
