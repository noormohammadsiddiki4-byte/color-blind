package com.colorblind.app

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.speech.RecognizerIntent
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import org.json.JSONObject
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private lateinit var web: WebView
    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private val FILE_CHOOSER_REQUEST = 1001

    private val VOICE_REQUEST = 1002
    private val VOICE_HOOK = """
        (function(){
          if (window.voiceHooked) return;
          window.voiceHooked = true;
          document.addEventListener('click', function(e){
            var b = document.getElementById('chipVoice');
            if (!b || !b.contains(e.target)) return;
            e.stopImmediatePropagation();
            e.preventDefault();
            var q = document.getElementById('q');
            AndroidVoice.start(/[\u0980-\u09FF]/.test(q.value) ? 'bn-BD' : 'en-US');
          }, true);
        })();
    """

    // Voice search through the phone's speech service (no mic permission needed)
    inner class VoiceBridge {
        @JavascriptInterface
        fun start(lang: String) = runOnUiThread {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            try {
                startActivityForResult(intent, VOICE_REQUEST)
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Voice search is not available", Toast.LENGTH_SHORT).show()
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
        }

        web.addJavascriptInterface(VoiceBridge(), "AndroidVoice")
        // Make the Voice button use the phone's speech service, whatever the page does
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                view?.evaluateJavascript(VOICE_HOOK, null)
            }
        }

        // Handle <input type="file"> so the gallery opens for photo picking
        web.webChromeClient = object : WebChromeClient() {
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

        // Color Blind — live site (version query busts CDN/WebView cache)
        web.loadUrl("https://noormohammadsiddiki4-byte.github.io/color-blind/?v=90")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == VOICE_REQUEST) {
            val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (resultCode == RESULT_OK && text != null) {
                web.evaluateJavascript(
                    "document.getElementById('q').value = ${JSONObject.quote(text)};" +
                    "document.getElementById('f').requestSubmit();", null)
            }
            return
        }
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

    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) {
            web.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
