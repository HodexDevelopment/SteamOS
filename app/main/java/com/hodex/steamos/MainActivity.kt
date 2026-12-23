package com.hodex.steamos

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private var pendingImageTargetGameId: String? = null
    private var pendingImageType: String? = null // "grid" or "hero"

    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null && pendingImageTargetGameId != null && pendingImageType != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            val prefs = getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)
            val key = "img_${pendingImageTargetGameId}_${pendingImageType}"
            prefs.edit().putString(key, uri.toString()).apply()

            val safeUri = uri.toString().replace("'", "\\'")
            webView.post {
                webView.evaluateJavascript(
                    "if(window.onAndroidImageSelected) window.onAndroidImageSelected('$pendingImageTargetGameId', '$pendingImageType', '$safeUri');",
                    null
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        webView = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = true
            settings.allowContentAccess = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            settings.cacheMode = WebSettings.LOAD_DEFAULT
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    restoreSavedBindingsAndImages()
                }
            }
            addJavascriptInterface(SteamBridge(), "AndroidBridge")
        }

        setContentView(webView)
        enableImmersiveFullscreen()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                webView.evaluateJavascript("if(window.handleAndroidBack) window.handleAndroidBack();", null)
            }
        })

        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
    }

    private fun enableImmersiveFullscreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { controller ->
                controller.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                controller.systemBarsBehavior =
                    WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                    or View.SYSTEM_UI_FLAG_FULLSCREEN
                    or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                )
        }
    }

    private fun restoreSavedBindingsAndImages() {
        val prefs = getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)
        val all = prefs.all
        val json = JSONObject()
        for ((k, v) in all) {
            if (v is String) {
                json.put(k, v)
            }
        }
        val payload = JSONObject.quote(json.toString())
        webView.evaluateJavascript(
            "if(window.restoreAndroidState) window.restoreAndroidState($payload);",
            null
        )
    }

    private fun vibrateTick(durationMs: Long = 16L) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                manager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    inner class SteamBridge {

        @JavascriptInterface
        fun haptic(type: String) {
            when (type) {
                "launch" -> vibrateTick(35L)
                "menu" -> vibrateTick(22L)
                else -> vibrateTick(12L)
            }
        }

        @JavascriptInterface
        fun launchGame(gameId: String) {
            runOnUiThread {
                val prefs = getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)
                val boundPackage = prefs.getString("pkg_$gameId", null)
                val boundShortcutUri = prefs.getString("shortcut_$gameId", null)

                if (!boundShortcutUri.isNullOrEmpty()) {
                    try {
                        val intent = Intent.parseUri(boundShortcutUri, Intent.URI_INTENT_SCHEME)
                        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(intent)
                        return@runOnUiThread
                    } catch (e: Exception) {
                        Toast.makeText(this@MainActivity, "Ошибка запуска ярлыка", Toast.LENGTH_SHORT).show()
                    }
                }

                if (!boundPackage.isNullOrEmpty()) {
                    val launchIntent = packageManager.getLaunchIntentForPackage(boundPackage)
                    if (launchIntent != null) {
                        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        startActivity(launchIntent)
                        return@runOnUiThread
                    }
                }

                Toast.makeText(
                    this@MainActivity,
                    "Сначала привяжи игру через OPTIONS -> Привязать приложение",
                    Toast.LENGTH_LONG
                ).show()
                openAppPicker(gameId)
            }
        }

        @JavascriptInterface
        fun openAppPicker(gameId: String) {
            runOnUiThread {
                val pm = packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = pm.queryIntentActivities(mainIntent, 0)
                    .sortedBy { it.loadLabel(pm).toString().lowercase() }

                val labels = Array(resolveInfos.size + 1) { index ->
                    if (index == 0) {
                        "⚡ Использовать сохранённый ярлык Winlator"
                    } else {
                        val info = resolveInfos[index - 1]
                        "${info.loadLabel(pm)} (${info.activityInfo.packageName})"
                    }
                }

                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Выбери приложение или ярлык")
                    .setItems(labels) { _, which ->
                        val prefs = getSharedPreferences("steamos_prefs", Context.MODE_PRIVATE)
                        if (which == 0) {
                            val shortcutIntent = prefs.getString("last_winlator_shortcut", null)
                            if (shortcutIntent != null) {
                                prefs.edit()
                                    .putString("shortcut_$gameId", shortcutIntent)
                                    .remove("pkg_$gameId")
                                    .apply()
                                Toast.makeText(this@MainActivity, "Ярлык Winlator привязан!", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Создай ярлык в Winlator и выбери SteamOS в списке",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        } else {
                            val selectedPkg = resolveInfos[which - 1].activityInfo.packageName
                            prefs.edit()
                                .putString("pkg_$gameId", selectedPkg)
                                .remove("shortcut_$gameId")
                                .apply()
                            Toast.makeText(this@MainActivity, "Приложение привязано!", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .setNegativeButton("Отмена", null)
                    .show()
            }
        }

        @JavascriptInterface
        fun pickCustomImage(gameId: String, imageType: String) {
            runOnUiThread {
                pendingImageTargetGameId = gameId
                pendingImageType = imageType
                pickImageLauncher.launch(arrayOf("image/*"))
            }
        }

        @JavascriptInterface
        fun exitToHome() {
            runOnUiThread {
                val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                startActivity(homeIntent)
            }
        }
    }
}
