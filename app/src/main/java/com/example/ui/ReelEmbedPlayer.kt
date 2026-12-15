package com.example.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.View
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.data.ReelLinks
import kotlinx.coroutines.delay

/**
 * Embed player for imported reels (YouTube / TikTok / Vimeo / Dailymotion).
 *
 * v6.5.2 playback fix. The v6.5 player loaded the provider embed URL as the
 * WebView's top-level page. That sends NO HTTP Referer, and since July 2025
 * YouTube refuses such embeds with Error 153 ("Video player configuration
 * error"); TikTok's player likewise stayed a black rectangle on Rakib's
 * phone. The player also had no WebChromeClient and third-party cookies
 * were off, which several provider players need.
 *
 * Now the embed runs in an <iframe> inside a tiny wrapper page loaded with
 * [EMBED_ORIGIN] as base URL, so the iframe request carries a real Referer
 * (our own live Worker domain, also passed as YouTube's `origin` param).
 * Only allowlisted provider URLs built by [ReelLinks] are ever framed —
 * never stored HTML.
 *
 * Sound is ON by default (Rakib's request); [muted] only flips when the user
 * taps mute, and the choice is remembered by the caller. The next reel can
 * be pre-warmed muted behind its thumbnail ([preload]) so swiping to it is
 * instant even on a weak network; at most one neighbour is kept warm.
 *
 * Never a black screen: thumbnail + spinner while loading, and on error or
 * timeout a thumbnail card with Retry / Open original.
 */
object ReelEmbedPlayer {
    /** Real https origin we own; gives embeds a valid Referer. */
    const val EMBED_ORIGIN = "https://convo-chat-companion.mr4425390.workers.dev/"

    /** Wrapper page framing one allowlisted embed URL. */
    fun wrapperHtml(embedUrl: String): String {
        val safe = embedUrl.replace("&", "&amp;").replace("\"", "&quot;")
        return """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}
            iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style>
            </head><body>
            <iframe src="$safe" referrerpolicy="strict-origin-when-cross-origin"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
              allowfullscreen></iframe>
            </body></html>
        """.trimIndent()
    }

    /** Best-effort JS to unmute/play the framed provider player in place. */
    fun unmuteScript(provider: String): String = when (provider.lowercase()) {
        // YouTube IFrame API command channel (enablejsapi=1 is in the URL).
        "youtube" -> """
            (function(){var f=document.querySelector('iframe');if(!f)return;
            ['unMute','playVideo'].forEach(function(fn){
              f.contentWindow.postMessage(JSON.stringify({event:'command',func:fn,args:[]}),'*');});})();
        """.trimIndent()
        // TikTok embed player postMessage commands.
        "tiktok" -> """
            (function(){var f=document.querySelector('iframe');if(!f)return;
            ['unMute','play'].forEach(function(t){
              f.contentWindow.postMessage({type:t},'*');});})();
        """.trimIndent()
        else -> ""
    }

    fun pauseScript(provider: String): String = when (provider.lowercase()) {
        "youtube" -> """
            (function(){var f=document.querySelector('iframe');if(!f)return;
            f.contentWindow.postMessage(JSON.stringify({event:'command',func:'pauseVideo',args:[]}),'*');})();
        """.trimIndent()
        "tiktok" -> """
            (function(){var f=document.querySelector('iframe');if(!f)return;
            f.contentWindow.postMessage({type:'pause'},'*');})();
        """.trimIndent()
        else -> ""
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ReelEmbedWebView(
    embedUrl: String,
    provider: String,
    sourceUrl: String,
    thumbnailUrl: String,
    title: String,
    active: Boolean,
    preload: Boolean,
    muted: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var reloadTick by remember(embedUrl) { mutableIntStateOf(0) }
    var loading by remember(embedUrl, reloadTick) { mutableStateOf(true) }
    var failed by remember(embedUrl, reloadTick) { mutableStateOf(false) }
    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val loadedKeyRef = remember { mutableStateOf("") }

    // The URL actually framed: a preloading neighbour always starts muted so
    // it can buffer silently; the active page uses the user's sound choice.
    val frameUrl = remember(embedUrl, active, preload, muted) {
        if (preload && !active) embedUrl
            .replace("mute=0", "mute=1")
            .replace("muted=0", "muted=1")
        else embedUrl
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef.value?.apply {
                stopLoading()
                loadUrl("about:blank")
                onPause()
                removeAllViews()
                destroy()
            }
            webViewRef.value = null
            loadedKeyRef.value = ""
        }
    }

    // Timeout: a player page that never finishes must not sit black forever.
    LaunchedEffect(embedUrl, reloadTick, active) {
        if (!active) return@LaunchedEffect
        delay(15_000)
        if (loading) { loading = false; failed = true }
    }

    // Becoming active after a muted preload: unmute in place, no reload, so
    // the buffered video keeps playing with sound from where it is.
    LaunchedEffect(active, muted) {
        val wv = webViewRef.value ?: return@LaunchedEffect
        if (active && !muted) {
            val script = ReelEmbedPlayer.unmuteScript(provider)
            if (script.isNotBlank()) wv.evaluateJavascript(script, null)
        } else if (!active) {
            val script = ReelEmbedPlayer.pauseScript(provider)
            if (script.isNotBlank()) wv.evaluateJavascript(script, null)
        }
    }

    Box(modifier.background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    webViewRef.value = this
                    setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Autoplay WITH sound: Rakib wants sound on by default.
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.setSupportZoom(false)
                    settings.builtInZoomControls = false
                    settings.loadWithOverviewMode = true
                    settings.useWideViewPort = true
                    settings.cacheMode = WebSettings.LOAD_DEFAULT
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    // Drop the "; wv" WebView marker: TikTok/YouTube treat
                    // plain Chrome-mobile UA as a normal browser embed.
                    settings.userAgentString = settings.userAgentString
                        .replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                            loading = true
                        }

                        override fun onPageFinished(view: WebView, url: String?) {
                            if (url != null && url != "about:blank") {
                                loading = false
                                failed = false
                                if (active && !muted) {
                                    val script = ReelEmbedPlayer.unmuteScript(provider)
                                    if (script.isNotBlank()) view.evaluateJavascript(script, null)
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: WebResourceError
                        ) {
                            if (request.isForMainFrame) {
                                loading = false
                                failed = true
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean {
                            if (!request.isForMainFrame) return false
                            val url = request.url.toString()
                            if (url == "about:blank") return false
                            // Main frame stays on our wrapper; provider pages
                            // live in the iframe. Anything else is blocked.
                            return !url.startsWith(ReelEmbedPlayer.EMBED_ORIGIN)
                        }
                    }
                    setBackgroundColor(android.graphics.Color.BLACK)
                }
            },
            update = { webView ->
                webViewRef.value = webView
                val key = "$frameUrl#$reloadTick"
                if (loadedKeyRef.value != key) {
                    // Only reload when the framed URL really changes (first
                    // load, retry, or mute toggle on the active page). A
                    // preloaded neighbour becoming active keeps its buffer.
                    val wasPreloadMuted = loadedKeyRef.value.startsWith(
                        frameUrl.replace("mute=0", "mute=1").replace("muted=0", "muted=1")
                    )
                    loadedKeyRef.value = key
                    if (!(active && wasPreloadMuted && reloadTick == 0)) {
                        loading = true
                        failed = false
                        webView.loadDataWithBaseURL(
                            ReelEmbedPlayer.EMBED_ORIGIN,
                            ReelEmbedPlayer.wrapperHtml(frameUrl),
                            "text/html",
                            "UTF-8",
                            null
                        )
                    } else {
                        loading = false
                    }
                }
            }
        )

        if ((loading || failed || (preload && !active)) && thumbnailUrl.isNotBlank()) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f)))
        }

        when {
            failed && active -> Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    "ভিডিও লোড হয়নি • Video could not load",
                    color = Color.White, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
                )
                Text(
                    "Net check করে আবার চেষ্টা করুন, অথবা original-এ খুলুন।",
                    color = Color.White.copy(alpha = .75f), fontSize = 12.sp, textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = { failed = false; loading = true; reloadTick++ }) {
                    Icon(Icons.Default.Refresh, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Retry • আবার চেষ্টা")
                }
                if (sourceUrl.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(sourceUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }) { Text("Open original", color = Color.White) }
                }
            }
            loading && active -> CircularProgressIndicator(
                color = Color.White,
                modifier = Modifier.align(Alignment.Center).size(44.dp)
            )
        }
    }
}
