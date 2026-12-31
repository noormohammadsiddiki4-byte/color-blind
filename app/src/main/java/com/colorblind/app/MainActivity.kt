package com.colorblind.app

import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import java.util.Locale
import android.util.Log
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val FILE_CHOOSER_REQUEST = 1001
    private val MIC_REQUEST = 1002
    private var pendingPermission: PermissionRequest? = null

    // RustXNG local metasearch server
    private var rxngProc: Process? = null
    private val RXNG_PORT = 29483

    // Reads translations aloud with the phone's voice engine
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    inner class TtsBridge {
        @JavascriptInterface
        fun speak(text: String, lang: String) {
            runOnUiThread {
                val engine = tts
                if (engine == null || !ttsReady) return@runOnUiThread
                engine.language = Locale.forLanguageTag(lang)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "translation")
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0b0f1a"))

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = true
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            // let the offline page (file://) reach the local RustXNG server
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = true
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = true
        }

        tts = TextToSpeech(this) { status -> ttsReady = status == TextToSpeech.SUCCESS }
        web.addJavascriptInterface(TtsBridge(), "AndroidTTS")
        web.webViewClient = WebViewClient()

        web.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                if (request == null) return
                val wantsAudio = request.resources.any {
                    it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                }
                if (!wantsAudio) { request.deny(); return }

                val granted = ContextCompat.checkSelfPermission(
                    this@MainActivity, android.Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED

                if (granted) {
                    request.grant(request.resources)
                } else {
                    pendingPermission = request
                    ActivityCompat.requestPermissions(
                        this@MainActivity,
                        arrayOf(android.Manifest.permission.RECORD_AUDIO),
                        MIC_REQUEST
                    )
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback
                return try {
                    val intent = params?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                        type = "image/*"
                        addCategory(Intent.CATEGORY_OPENABLE)
                    }
                    startActivityForResult(
                        Intent.createChooser(intent, "Choose a photo"),
                        FILE_CHOOSER_REQUEST
                    )
                    true
                } catch (e: Exception) {
                    filePathCallback = null
                    false
                }
            }
        }

        setContentView(web)

        // Start the bundled RustXNG metasearch server, then load the app.
        startRustXNG()

        // Load the offline web app from assets (no external server needed).
        web.loadUrl("file:///android_asset/web/index.html")
    }

    /**
     * Launch the RustXNG binary as a local metasearch server on
     * 127.0.0.1:RXNG_PORT. The binary ships as a native library
     * (lib/arm64-v8a/librustxng.so) so Android allows executing it
     * directly from the app's native library directory.
     */
    private fun startRustXNG() {
        try {
            val bin = File(applicationInfo.nativeLibraryDir, "librustxng.so")
            if (!bin.exists()) {
                Log.e("ColorBlind", "RustXNG binary missing at ${bin.absolutePath}")
                return
            }

            val pb = ProcessBuilder(
                bin.absolutePath,
                "--bind", "127.0.0.1",
                "--port", RXNG_PORT.toString()
            )
            pb.directory(filesDir)
            pb.redirectErrorStream(true)
            rxngProc = pb.start()
            Log.i("ColorBlind", "RustXNG started on port $RXNG_PORT")
        } catch (e: Exception) {
            Log.e("ColorBlind", "RustXNG failed to start", e)
        }
    }

    override fun onDestroy() {
        try { rxngProc?.destroy() } catch (e: Exception) {}
        rxngProc = null
        tts?.shutdown()
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == FILE_CHOOSER_REQUEST) {
            val results: Array<Uri>? = when {
                resultCode != RESULT_OK -> null
                data?.dataString != null -> arrayOf(Uri.parse(data.dataString))
                data?.clipData != null -> {
                    val clip = data.clipData!!
                    Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
                }
                else -> null
            }
            filePathCallback?.onReceiveValue(results)
            filePathCallback = null
            return
        }
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == MIC_REQUEST) {
            val req = pendingPermission
            pendingPermission = null
            if (req == null) return
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                req.grant(req.resources)
            } else {
                req.deny()
            }
        }
    }

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) {
            web.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
