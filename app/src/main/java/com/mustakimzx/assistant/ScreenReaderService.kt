package com.mustakimzx.assistant

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.abs

class ScreenReaderService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: ScreenReaderService? = null
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var windowManager: WindowManager? = null
    private var floatingButtonView: View? = null
    private var floatingAnswerView: View? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    // बिना बटन दबाए स्क्रीन नहीं पढ़ेगा — इसलिए यहाँ कोई auto-read नहीं किया गया है।
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        super.onDestroy()
        hideFloatingButton()
        hideFloatingAnswer()
        instance = null
    }

    fun showFloatingButton() {
        if (floatingButtonView != null) return
        if (!Settings.canDrawOverlays(this)) return

        val wm = windowManager ?: (getSystemService(Context.WINDOW_SERVICE) as WindowManager).also {
            windowManager = it
        }

        val view = LayoutInflater.from(this).inflate(R.layout.floating_button, null)
        val btnAsk = view.findViewById<TextView>(R.id.btnFloatAsk)

        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 320
        }

        setupDragAndClick(btnAsk, params, wm, view) {
            onFloatingButtonClicked()
        }

        wm.addView(view, params)
        floatingButtonView = view
    }

    fun hideFloatingButton() {
        floatingButtonView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatingButtonView = null
        hideFloatingAnswer()
    }

    fun isFloatingButtonVisible(): Boolean = floatingButtonView != null

    @SuppressLint("ClickableViewAccessibility")
    private fun setupDragAndClick(
        target: View,
        params: WindowManager.LayoutParams,
        wm: WindowManager,
        rootView: View,
        onClick: () -> Unit
    ) {
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f
        var moved = false

        target.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - initialTouchX).toInt()
                    val dy = (event.rawY - initialTouchY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) {
                        moved = true
                    }
                    params.x = initialX + dx
                    params.y = initialY + dy
                    try {
                        wm.updateViewLayout(rootView, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        onClick()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun onFloatingButtonClicked() {
        val prefs = getSharedPreferences("mustakimzx_prefs", Context.MODE_PRIVATE)
        val apiKey = prefs.getString("api_key", "").orEmpty()
        val language = prefs.getString("language", "Hindi").orEmpty()

        val capturedText = captureCurrentScreenText()
        showFloatingAnswer("सवाल और विकल्प (A, B, C, D) पढ़े जा रहे हैं...\nGemini AI उत्तर तैयार कर रहा है...")

        serviceScope.launch {
            val answer = GeminiClient.solveQuestion(
                apiKey = apiKey,
                screenText = capturedText,
                language = language
            )
            updateFloatingAnswer(answer)
        }
    }

    private fun captureCurrentScreenText(): String {
        val root = rootInActiveWindow ?: return ""
        val lines = mutableListOf<String>()
        val ownPackage = packageName

        fun traverse(node: AccessibilityNodeInfo?) {
            if (node == null) return
            if (node.packageName?.toString() == ownPackage) return

            val text = node.text?.toString()?.trim()
            val desc = node.contentDescription?.toString()?.trim()
            val candidate = when {
                !text.isNullOrBlank() -> text
                !desc.isNullOrBlank() -> desc
                else -> null
            }
            if (candidate != null && candidate.length > 1) {
                lines.add(candidate)
            }

            for (i in 0 until node.childCount) {
                traverse(node.getChild(i))
            }
        }

        traverse(root)
        return lines.distinct().joinToString("\n").take(3500)
    }

    private fun showFloatingAnswer(initialMessage: String) {
        if (!Settings.canDrawOverlays(this)) return
        val wm = windowManager ?: return

        if (floatingAnswerView == null) {
            val view = LayoutInflater.from(this).inflate(R.layout.floating_answer, null)
            view.findViewById<TextView>(R.id.btnCloseAnswer).setOnClickListener {
                hideFloatingAnswer()
            }

            val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }

            wm.addView(view, params)
            floatingAnswerView = view
        }

        updateFloatingAnswer(initialMessage)
    }

    private fun updateFloatingAnswer(text: String) {
        floatingAnswerView?.findViewById<TextView>(R.id.tvAnswerText)?.text = text
    }

    fun hideFloatingAnswer() {
        floatingAnswerView?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }
        floatingAnswerView = null
    }
}
