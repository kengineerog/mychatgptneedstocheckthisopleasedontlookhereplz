package com.tankrobot.brain

import android.content.Context
import android.content.pm.PackageManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build

/** Reads the active graphics driver. This is hardware inventory, not a model benchmark. */
object GpuDiagnostics {
    fun describe(context: Context): String {
        val cpuCount = Runtime.getRuntime().availableProcessors()
        val abis = Build.SUPPORTED_ABIS.joinToString()
        val packageManager = context.packageManager
        val vulkanLevel = if (Build.VERSION.SDK_INT >= 24) {
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL)
        } else false
        val vulkanVersion = if (Build.VERSION.SDK_INT >= 24) {
            packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        } else false

        val gl = readOpenGlInfo()
        return buildString {
            appendLine("CPU logical processors: $cpuCount")
            appendLine("Supported ABIs: $abis")
            appendLine("OpenGL vendor: ${gl.first}")
            appendLine("OpenGL renderer: ${gl.second}")
            appendLine("OpenGL version: ${gl.third}")
            appendLine("Vulkan hardware-level feature: $vulkanLevel")
            appendLine("Vulkan hardware-version feature: $vulkanVersion")
            appendLine()
            append("YOLO26n uses the LiteRT GPU delegate when the device driver and exported model support it; otherwise it falls back to CPU. This report identifies the graphics driver but is not a throughput benchmark. FunctionGemma uses the CPU backend in this release.")
        }
    }

    private fun readOpenGlInfo(): Triple<String, String, String> {
        var display = EGL14.EGL_NO_DISPLAY
        var surface = EGL14.EGL_NO_SURFACE
        var context = EGL14.EGL_NO_CONTEXT
        try {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display == EGL14.EGL_NO_DISPLAY) return Triple("unavailable", "unavailable", "unavailable")
            val versions = IntArray(2)
            if (!EGL14.eglInitialize(display, versions, 0, versions, 1)) {
                return Triple("unavailable", "unavailable", "unavailable")
            }
            val attributes = intArrayOf(
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, configs.size, count, 0) || count[0] == 0) {
                return Triple("unavailable", "unavailable", "unavailable")
            }
            val config = configs[0] ?: return Triple("unavailable", "unavailable", "unavailable")
            val pbufferAttributes = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
            surface = EGL14.eglCreatePbufferSurface(display, config, pbufferAttributes, 0)
            if (surface == EGL14.EGL_NO_SURFACE) return Triple("unavailable", "unavailable", "unavailable")
            val contextAttributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, contextAttributes, 0)
            if (context == EGL14.EGL_NO_CONTEXT || !EGL14.eglMakeCurrent(display, surface, surface, context)) {
                return Triple("unavailable", "unavailable", "unavailable")
            }
            val vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "unknown"
            val renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "unknown"
            val version = GLES20.glGetString(GLES20.GL_VERSION) ?: "unknown"
            return Triple(vendor, renderer, version)
        } catch (_: Exception) {
            return Triple("unavailable", "unavailable", "unavailable")
        } finally {
            if (display != EGL14.EGL_NO_DISPLAY) {
                try { EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT) } catch (_: Exception) { }
                if (surface != EGL14.EGL_NO_SURFACE) try { EGL14.eglDestroySurface(display, surface) } catch (_: Exception) { }
                if (context != EGL14.EGL_NO_CONTEXT) try { EGL14.eglDestroyContext(display, context) } catch (_: Exception) { }
                try { EGL14.eglTerminate(display) } catch (_: Exception) { }
            }
        }
    }
}
