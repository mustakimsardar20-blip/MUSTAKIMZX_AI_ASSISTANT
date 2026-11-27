package com.mustakimzx.assistant

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.RadioButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val prefs = getSharedPreferences("mustakimzx_prefs", Context.MODE_PRIVATE)
        val etApiKey = findViewById<EditText>(R.id.etApiKey)
        val rbHindi = findViewById<RadioButton>(R.id.rbHindi)
        val rbEnglish = findViewById<RadioButton>(R.id.rbEnglish)
        val rbUrdu = findViewById<RadioButton>(R.id.rbUrdu)
        val btnSaveSettings = findViewById<Button>(R.id.btnSaveSettings)
        val btnOverlayPerm = findViewById<Button>(R.id.btnOverlayPerm)
        val btnAccessibilityPerm = findViewById<Button>(R.id.btnAccessibilityPerm)
        val btnToggleFloating = findViewById<Button>(R.id.btnToggleFloating)
        val tvStatus = findViewById<TextView>(R.id.tvStatus)

        etApiKey.setText(prefs.getString("api_key", ""))
        when (prefs.getString("language", "Hindi")) {
            "English" -> rbEnglish.isChecked = true
            "Urdu" -> rbUrdu.isChecked = true
            else -> rbHindi.isChecked = true
        }

        btnSaveSettings.setOnClickListener {
            val key = etApiKey.text.toString().trim()
            val selectedLang = when {
                rbEnglish.isChecked -> "English"
                rbUrdu.isChecked -> "Urdu"
                else -> "Hindi"
            }
            prefs.edit()
                .putString("api_key", key)
                .putString("language", selectedLang)
                .apply()

            Toast.makeText(this, "सेटिंग्स सेव हो गईं ($selectedLang)", Toast.LENGTH_SHORT).show()
            updateStatus(tvStatus)
        }

        btnOverlayPerm.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Overlay अनुमति पहले से चालू है", Toast.LENGTH_SHORT).show()
            }
        }

        btnAccessibilityPerm.setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        btnToggleFloating.setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "पहले Floating Overlay अनुमति दें", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            val service = ScreenReaderService.instance
            if (service == null) {
                Toast.makeText(this, "पहले Accessibility Service चालू करें", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (service.isFloatingButtonVisible()) {
                service.hideFloatingButton()
                Toast.makeText(this, "Floating Button छिपा दिया गया", Toast.LENGTH_SHORT).show()
            } else {
                service.showFloatingButton()
                Toast.makeText(this, "Floating Button स्क्रीन पर दिख रहा है", Toast.LENGTH_SHORT).show()
            }
            updateStatus(tvStatus)
        }

        updateStatus(tvStatus)
    }

    override fun onResume() {
        super.onResume()
        findViewById<TextView>(R.id.tvStatus)?.let { updateStatus(it) }
    }

    private fun updateStatus(tvStatus: TextView) {
        val overlayOk = Settings.canDrawOverlays(this)
        val service = ScreenReaderService.instance
        val serviceOk = service != null
        val floatingVisible = service?.isFloatingButtonVisible() == true
        val prefs = getSharedPreferences("mustakimzx_prefs", Context.MODE_PRIVATE)
        val hasKey = !prefs.getString("api_key", "").isNullOrBlank()
        val lang = prefs.getString("language", "Hindi")

        tvStatus.text = """
            स्थिति:
            • API Key सेव: ${if (hasKey) "हाँ" else "नहीं"}
            • भाषा: $lang
            • Overlay अनुमति: ${if (overlayOk) "चालू" else "बंद"}
            • Accessibility Service: ${if (serviceOk) "चालू" else "बंद"}
            • Floating Button: ${if (floatingVisible) "स्क्रीन पर सक्रिय" else "बंद"}
        """.trimIndent()
    }
}
