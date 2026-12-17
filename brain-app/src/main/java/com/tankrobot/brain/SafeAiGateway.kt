package com.tankrobot.brain

import org.json.JSONObject

/**
 * Safety boundary for a future FunctionGemma integration.
 * Model output is parsed as a suggestion; it is never sent directly to motor GPIO/PWM.
 */
class SafeAiGateway {
    enum class Tool { GET_STATUS, DRAFT_WARNING, REQUEST_RETURN_HOME, PAUSE_AUTONOMY }

    data class ValidatedRequest(val tool: Tool, val arguments: JSONObject)

    fun validate(modelJson: String): ValidatedRequest? {
        return try {
            val input = JSONObject(modelJson)
            val name = input.optString("tool")
            val args = input.optJSONObject("arguments") ?: JSONObject()
            val tool = when (name) {
                "get_status" -> Tool.GET_STATUS
                "draft_warning" -> Tool.DRAFT_WARNING
                "request_return_home" -> Tool.REQUEST_RETURN_HOME
                "pause_autonomy" -> Tool.PAUSE_AUTONOMY
                else -> return null
            }
            if (tool == Tool.DRAFT_WARNING && args.optString("text").length > 180) return null
            ValidatedRequest(tool, args)
        } catch (_: Exception) { null }
    }

    fun execute(request: ValidatedRequest, imu: JSONObject, esp32: JSONObject): JSONObject {
        return when (request.tool) {
            Tool.GET_STATUS -> JSONObject().put("ok", true).put("imu", imu).put("esp32", esp32)
            Tool.DRAFT_WARNING -> JSONObject().put("ok", true)
                .put("draft", request.arguments.optString("text").take(180))
                .put("requiresUserApproval", true)
            Tool.REQUEST_RETURN_HOME -> JSONObject().put("ok", false)
                .put("reason", "Return-to-Home is blocked until validated visual localization is installed")
            Tool.PAUSE_AUTONOMY -> JSONObject().put("ok", true).put("message", "Autonomy pause requested")
        }
    }
}

/** No motion-producing implementation is provided until a tested localization provider exists. */
class ReturnHomeSafetyGate {
    data class Readiness(val ready: Boolean, val reasons: List<String>)

    fun evaluate(
        routeRecorded: Boolean,
        frontCameraAvailable: Boolean,
        rearCameraAvailable: Boolean,
        visualLocalizationInstalled: Boolean,
        imuCalibrated: Boolean,
        obstacleMonitorHealthy: Boolean,
        controllerConnected: Boolean,
        estopActive: Boolean
    ): Readiness {
        val reasons = mutableListOf<String>()
        if (!routeRecorded) reasons += "No recorded route"
        if (!frontCameraAvailable) reasons += "Front camera unavailable"
        if (!rearCameraAvailable) reasons += "Rear camera unavailable"
        if (!visualLocalizationInstalled) reasons += "Visual-inertial localization is not installed"
        if (!imuCalibrated) reasons += "Phone mounting reference is not calibrated"
        if (!obstacleMonitorHealthy) reasons += "Obstacle monitor is not healthy"
        if (!controllerConnected) reasons += "No active supervisor controller"
        if (estopActive) reasons += "E-stop is active"
        return Readiness(reasons.isEmpty(), reasons)
    }
}
