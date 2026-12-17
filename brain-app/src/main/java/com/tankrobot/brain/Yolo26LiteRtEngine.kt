package com.tankrobot.brain

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.ai.edge.litert.Accelerator
import com.google.ai.edge.litert.CompiledModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.max
import kotlin.math.min

/** YOLO26n LiteRT runner for Ultralytics' FP32 640x640 export. */
class Yolo26LiteRtEngine(private val modelFile: File) : AutoCloseable {
    data class Detection(val label: String, val classId: Int, val confidence: Float,
                         val left: Float, val top: Float, val right: Float, val bottom: Float)
    data class Result(val detections: List<Detection>, val inferenceMs: Long, val backend: String)

    companion object {
        const val INPUT_SIZE = 640
        private val COCO = listOf(
            "person","bicycle","car","motorcycle","airplane","bus","train","truck","boat","traffic light",
            "fire hydrant","stop sign","parking meter","bench","bird","cat","dog","horse","sheep","cow",
            "elephant","bear","zebra","giraffe","backpack","umbrella","handbag","tie","suitcase","frisbee",
            "skis","snowboard","sports ball","kite","baseball bat","baseball glove","skateboard","surfboard","tennis racket","bottle",
            "wine glass","cup","fork","knife","spoon","bowl","banana","apple","sandwich","orange",
            "broccoli","carrot","hot dog","pizza","donut","cake","chair","couch","potted plant","bed",
            "dining table","toilet","tv","laptop","mouse","remote","keyboard","cell phone","microwave","oven",
            "toaster","sink","refrigerator","book","clock","vase","scissors","teddy bear","hair drier","toothbrush"
        )
    }

    private var compiled: CompiledModel? = null
    private var backendName = "not loaded"
    private var closed = false

    @Synchronized fun load(): String {
        check(modelFile.exists() && modelFile.length() > 1_000_000L) { "YOLO26n model file missing: ${modelFile.absolutePath}" }
        closeModel()
        var failure: Throwable? = null
        try {
            compiled = CompiledModel.create(modelFile.absolutePath, CompiledModel.Options(Accelerator.GPU))
            backendName = "LiteRT GPU (driver-selected)"
            return backendName
        } catch (t: Throwable) { failure = t }
        try {
            compiled = CompiledModel.create(modelFile.absolutePath, CompiledModel.Options(Accelerator.CPU))
            backendName = "LiteRT CPU fallback"
            return backendName
        } catch (cpu: Throwable) {
            throw IllegalStateException("LiteRT could not load YOLO26n on GPU or CPU. GPU: ${failure?.message}; CPU: ${cpu.message}", cpu)
        }
    }

    @Synchronized fun inferJpeg(jpeg: ByteArray, threshold: Float = 0.45f): Result {
        check(!closed) { "YOLO engine is closed" }
        val runtime = compiled ?: throw IllegalStateException("YOLO model is not loaded")
        val started = System.nanoTime()
        val bitmap = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
            ?: throw IllegalArgumentException("Camera frame is not a readable JPEG")
        val scaled = Bitmap.createScaledBitmap(bitmap, INPUT_SIZE, INPUT_SIZE, true)
        val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
        scaled.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        val input = FloatArray(1 * 3 * INPUT_SIZE * INPUT_SIZE)
        val plane = INPUT_SIZE * INPUT_SIZE
        for (i in pixels.indices) {
            val px = pixels[i]
            input[i] = ((px shr 16) and 0xff) / 255f
            input[plane + i] = ((px shr 8) and 0xff) / 255f
            input[2 * plane + i] = (px and 0xff) / 255f
        }
        if (scaled !== bitmap) scaled.recycle()
        bitmap.recycle()

        val inputBuffers = runtime.createInputBuffers()
        val outputBuffers = runtime.createOutputBuffers()
        require(inputBuffers.isNotEmpty() && outputBuffers.isNotEmpty()) { "Unexpected YOLO26n model tensor layout" }
        inputBuffers[0].writeFloat(input)
        runtime.run(inputBuffers, outputBuffers)
        val output = outputBuffers[0].readFloat()
        // Ultralytics YOLO26n end-to-end LiteRT export: 300 rows of [x1,y1,x2,y2,score,class].
        require(output.size >= 6 && output.size % 6 == 0) {
            "Unexpected output tensor length ${output.size}; export a YOLO26n LiteRT detect model with nms=False (rows of six values)."
        }
        val found = ArrayList<Detection>()
        var i = 0
        // Ultralytics LiteRT nms=False exports may return normalized [0,1] xyxy or pixel xyxy.
        val coordinatesLookNormalized = output.take(minOf(output.size, 24)).filterIndexed { index, _ -> index % 6 < 4 }
            .all { it >= -0.01f && it <= 1.01f }
        val coordinateScale = if (coordinatesLookNormalized) INPUT_SIZE.toFloat() else 1f
        while (i + 5 < output.size) {
            val score = output[i + 4]
            val classId = output[i + 5].toInt()
            if (score >= threshold && classId in 0 until COCO.size) {
                val x1 = (output[i] * coordinateScale).coerceIn(0f, INPUT_SIZE.toFloat())
                val y1 = (output[i + 1] * coordinateScale).coerceIn(0f, INPUT_SIZE.toFloat())
                val x2 = (output[i + 2] * coordinateScale).coerceIn(0f, INPUT_SIZE.toFloat())
                val y2 = (output[i + 3] * coordinateScale).coerceIn(0f, INPUT_SIZE.toFloat())
                if (x2 > x1 && y2 > y1) {
                    found += Detection(COCO[classId], classId, score,
                        x1 / INPUT_SIZE, y1 / INPUT_SIZE, x2 / INPUT_SIZE, y2 / INPUT_SIZE)
                }
            }
            i += 6
        }
        val ms = (System.nanoTime() - started) / 1_000_000L
        return Result(found.sortedByDescending { it.confidence }.take(30), ms, backendName)
    }

    fun toJson(result: Result, camera: String): JSONObject {
        val array = JSONArray()
        result.detections.forEach { d ->
            array.put(JSONObject().put("label", d.label).put("classId", d.classId)
                .put("confidence", d.confidence.toDouble()).put("left", d.left.toDouble())
                .put("top", d.top.toDouble()).put("right", d.right.toDouble()).put("bottom", d.bottom.toDouble()))
        }
        return JSONObject().put("camera", camera).put("inferenceMs", result.inferenceMs)
            .put("backend", result.backend).put("count", result.detections.size).put("detections", array)
            .put("possibleObstacle", result.detections.any { it.confidence >= 0.62f && (it.right - it.left) > 0.12f && (it.bottom - it.top) > 0.12f })
    }

    private fun closeModel() { try { compiled?.close() } catch (_: Exception) { }; compiled = null }
    @Synchronized override fun close() { closed = true; closeModel() }
}
