package com.example.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import org.json.JSONObject

/**
 * Embed player for imported reels (YouTube / TikTok / Vimeo / Dailymotion).
 *
 * v6.5.3 strategy chain. v6.5.2 framed the provider embed in a local wrapper
 * page via loadDataWithBaseURL, but TikTok/YouTube still showed black on
 * Rakib's phone, and onPageFinished was treated as success even though the
 * provider player inside the iframe never started. Now:
 *
 *  0. Server page: a real HTML page served by our Worker
 *     (GET /embed/reel?provider=&id=&muted=&autoplay=1&poster=) framing the
 *     official provider iframe. It reports playback through the JS bridge
 *     `window.AndroidBridge.onReelEvent(json)` with events
 *     ready / playing / paused / error (with code) / muted, and accepts
 *     commands via `window.postMessage({type:'convo-reel-command',
 *     command:'mute'|'unmute'|'play'|'pause'}, '*')`.
 *  1. Local wrapper: the v6.5.2 loadDataWithBaseURL iframe page, upgraded
 *     with the same bridge + command listener (provider postMessage events
 *     are translated to the same event names), so both strategies behave
 *     identically from Kotlin's side.
 *  2. Thumbnail card with Retry / Open original and a small diagnostic line
 *     (provider + per-strategy failure reason) so a screenshot shows why.
 *
 * Success means a bridge `ready`/`playing` event — never onPageFinished
 * alone. If no bridge event arrives within the strategy timeout (or the
 * main frame errors), the chain advances. A page that finished loading gets
 * a grace period before the timeout can fire, so a slow-but-working player
 * is not failed early; for the local wrapper with providers whose bridge is
 * best-effort (Vimeo/Dailymotion/unknown), a finished page with no error
 * after the grace period is revealed instead of false-failing to the card.
 *
 * Sound is ON by default (Rakib's request). Mute/active changes never reload
 * the WebView — they send bridge commands — so a muted preloaded neighbour
 * keeps its buffer and simply unmutes when it becomes active.
 *
 * Never a black screen: thumbnail + spinner while loading, diagnostic card
 * on failure.
 */
object ReelEmbedPlayer {
    /** Real https origin we own; gives embeds a valid Referer. */
    const val EMBED_ORIGIN = "https://convo-chat-companion.mr4425390.workers.dev/"
    const val WORKER_HOST = "convo-chat-companion.mr4425390.workers.dev"

    const val STRATEGY_SERVER = 0
    const val STRATEGY_LOCAL = 1

    /** Bridge ready/playing deadline for the active page, per strategy. */
    const val SERVER_TIMEOUT_ACTIVE_MS = 12_000L
    const val LOCAL_TIMEOUT_ACTIVE_MS = 10_000L

    /** Preloaded/inactive pages get longer; they are not blocking the user. */
    const val TIMEOUT_PRELOAD_MS = 20_000L

    /** After onPageFinished, wait at least this long for a bridge event. */
    const val PAGE_FINISHED_GRACE_MS = 5_000L

    private val PROVIDERS = setOf("youtube", "tiktok", "vimeo", "dailymotion")
    private val COMMANDS = setOf("mute", "unmute", "play", "pause", "volume", "restart")
    private val BRIDGE_EVENTS = setOf("ready", "playing", "paused", "error", "muted", "ended")

    /** Worker server-page URL for strategy 0; "" for unknown provider/id. */
    fun serverPageUrl(
        provider: String, videoId: String, muted: Boolean, posterUrl: String,
        blur: Boolean = true, aspectRatio: Float = 0f, loop: Boolean = true
    ): String {
        val p = provider.lowercase()
        if (p !in PROVIDERS || !videoId.matches(Regex("[A-Za-z0-9_-]{1,30}"))) return ""
        val builder = Uri.Builder()
            .scheme("https")
            .authority(WORKER_HOST)
            .appendPath("embed")
            .appendPath("reel")
            .appendQueryParameter("provider", p)
            .appendQueryParameter("id", videoId)
            .appendQueryParameter("muted", if (muted) "1" else "0")
            .appendQueryParameter("autoplay", "1")
            // v6.9: blurred fill on/off, intrinsic aspect, loop vs auto-scroll.
            .appendQueryParameter("blur", if (blur) "1" else "0")
            .appendQueryParameter("loop", if (loop) "1" else "0")
        if (aspectRatio > 0f) {
            builder.appendQueryParameter(
                "ar", String.format(java.util.Locale.US, "%.4f", aspectRatio)
            )
        }
        if (posterUrl.startsWith("https://") && posterUrl.length <= 2048) {
            builder.appendQueryParameter("poster", posterUrl)
        }
        return builder.build().toString()
    }

    /**
     * Local wrapper page (strategy 1) framing one allowlisted embed URL.
     * Implements the same contract as the Worker page: forwards
     * `convo-reel-command` postMessages to the provider iframe and reports
     * provider player events through AndroidBridge. An iframe `load` is
     * deliberately NOT reported as ready — a blocked/black player page
     * loads too; only real player API events count.
     */
    fun wrapperHtml(embedUrl: String, provider: String = ""): String {
        val safe = embedUrl.replace("&", "&amp;").replace("\"", "&quot;")
        val safeProvider = provider.lowercase().takeIf { it in PROVIDERS }.orEmpty()
        return """
            <!doctype html><html><head>
            <meta name="viewport" content="width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body{margin:0;padding:0;background:#000;height:100%;overflow:hidden}
            iframe{position:absolute;inset:0;width:100%;height:100%;border:0}</style>
            </head><body>
            <iframe id="f" src="$safe" referrerpolicy="strict-origin-when-cross-origin"
              allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture; web-share"
              allowfullscreen></iframe>
            <script>
            (function(){
              var PROVIDER = '$safeProvider';
              var frame = document.getElementById('f');
              function send(type, code){
                try { AndroidBridge.onReelEvent(JSON.stringify({type:type, code:String(code||'')})); } catch(e){}
              }
              function forward(cmd){
                if (!frame || !frame.contentWindow) return;
                var w = frame.contentWindow;
                try {
                  if (cmd === 'volume') {
                    // Unmute alone restores the provider's remembered (often
                    // low) volume; force full volume explicitly (v7.2).
                    if (PROVIDER === 'youtube') w.postMessage(JSON.stringify({event:'command', func:'setVolume', args:[100]}), '*');
                    else if (PROVIDER === 'vimeo') w.postMessage(JSON.stringify({method:'setVolume', value:1}), '*');
                    else if (PROVIDER === 'tiktok') w.postMessage({'x-tiktok-player':true, type:'unMute'}, '*');
                    else if (PROVIDER === 'dailymotion') w.postMessage('setVolume:1', '*');
                  } else if (cmd === 'restart') {
                    if (PROVIDER === 'youtube') { w.postMessage(JSON.stringify({event:'command', func:'seekTo', args:[0,true]}), '*'); w.postMessage(JSON.stringify({event:'command', func:'playVideo', args:[]}), '*'); }
                    else if (PROVIDER === 'vimeo') { w.postMessage(JSON.stringify({method:'setCurrentTime', value:0}), '*'); w.postMessage(JSON.stringify({method:'play'}), '*'); }
                    else if (PROVIDER === 'tiktok') { w.postMessage({'x-tiktok-player':true, type:'seekTo', value:0}, '*'); w.postMessage({'x-tiktok-player':true, type:'play'}, '*'); }
                    else if (PROVIDER === 'dailymotion') { w.postMessage(JSON.stringify({command:'seek', parameters:[0]}), '*'); w.postMessage(JSON.stringify({command:'play'}), '*'); }
                  } else if (PROVIDER === 'youtube') {
                    var fn = {mute:'mute', unmute:'unMute', play:'playVideo', pause:'pauseVideo'}[cmd];
                    if (fn) w.postMessage(JSON.stringify({event:'command', func:fn, args:[]}), '*');
                  } else if (PROVIDER === 'tiktok') {
                    var t = {mute:'mute', unmute:'unMute', play:'play', pause:'pause'}[cmd];
                    if (t) w.postMessage({'x-tiktok-player':true, type:t}, '*');
                  } else if (PROVIDER === 'vimeo') {
                    if (cmd === 'mute') w.postMessage(JSON.stringify({method:'setVolume', value:0}), '*');
                    else if (cmd === 'unmute') w.postMessage(JSON.stringify({method:'setVolume', value:1}), '*');
                    else w.postMessage(JSON.stringify({method:cmd}), '*');
                  } else if (PROVIDER === 'dailymotion') {
                    w.postMessage(cmd, '*');
                  }
                } catch(e){}
              }
              window.addEventListener('message', function(e){
                var d = e.data;
                if (d && typeof d === 'object' && d.type === 'convo-reel-command') {
                  forward(d.command);
                  return;
                }
                var o = null, s = '';
                if (typeof d === 'string') {
                  s = d;
                  if (s.charAt(0) === '{') { try { o = JSON.parse(s); } catch(err){} }
                } else if (d && typeof d === 'object') {
                  o = d;
                }
                if (o) {
                  var ev = o.event || o.type || o.method || '';
                  var v = (o.info !== undefined) ? o.info :
                          (o.data !== undefined) ? o.data : o.value;
                  if (ev === 'onReady' || ev === 'onPlayerReady' || ev === 'ready' || ev === 'loaded') {
                    send('ready');
                  } else if (ev === 'onStateChange') {
                    if (v === 1 || v === 'playing') send('playing');
                    else if (v === 2 || v === 'paused') send('paused');
                    else if (v === 0 || v === 'ended') send('ended');
                  } else if (ev === 'playing' || ev === 'play') {
                    send('playing');
                  } else if (ev === 'paused' || ev === 'pause') {
                    send('paused');
                  } else if (ev === 'ended' || ev === 'finish' || ev === 'end') {
                    send('ended');
                  } else if (ev === 'onError' || ev === 'error') {
                    send('error', (o.info !== undefined) ? o.info : (o.code || o.data || ''));
                  } else if (ev === 'onMute' || ev === 'muteChange' || ev === 'volumechange') {
                    send('muted');
                  }
                } else if (s) {
                  if (s === 'playing' || s === 'play') send('playing');
                  else if (s === 'paused' || s === 'pause') send('paused');
                  else if (s === 'ended' || s === 'finish') send('ended');
                  else if (s === 'ready' || s === 'apiready') send('ready');
                }
              });
            })();
            </script>
            </body></html>
        """.trimIndent()
    }

    /**
     * JS that sends one command to whichever strategy page is loaded: the
     * contract postMessage (handled by both the Worker page and the local
     * wrapper) plus a direct provider-iframe forward as belt-and-braces.
     * All commands are idempotent, so double delivery is harmless.
     */
    fun commandScript(command: String, provider: String): String {
        val cmd = command.lowercase().takeIf { it in COMMANDS } ?: return ""
        val p = provider.lowercase().takeIf { it in PROVIDERS }.orEmpty()
        return """
            (function(){
              try { window.postMessage({type:'convo-reel-command', command:'$cmd'}, '*'); } catch(e){}
              var f = document.querySelector('iframe');
              if (!f || !f.contentWindow) return;
              var w = f.contentWindow, cmd = '$cmd', provider = '$p';
              try {
                if (cmd === 'volume') {
                  if (provider === 'youtube') w.postMessage(JSON.stringify({event:'command', func:'setVolume', args:[100]}), '*');
                  else if (provider === 'vimeo') w.postMessage(JSON.stringify({method:'setVolume', value:1}), '*');
                  else if (provider === 'tiktok') w.postMessage({'x-tiktok-player':true, type:'unMute'}, '*');
                  else if (provider === 'dailymotion') w.postMessage('setVolume:1', '*');
                } else if (cmd === 'restart') {
                  if (provider === 'youtube') { w.postMessage(JSON.stringify({event:'command', func:'seekTo', args:[0,true]}), '*'); w.postMessage(JSON.stringify({event:'command', func:'playVideo', args:[]}), '*'); }
                  else if (provider === 'vimeo') { w.postMessage(JSON.stringify({method:'setCurrentTime', value:0}), '*'); w.postMessage(JSON.stringify({method:'play'}), '*'); }
                  else if (provider === 'tiktok') { w.postMessage({'x-tiktok-player':true, type:'seekTo', value:0}, '*'); w.postMessage({'x-tiktok-player':true, type:'play'}, '*'); }
                  else if (provider === 'dailymotion') { w.postMessage(JSON.stringify({command:'seek', parameters:[0]}), '*'); w.postMessage(JSON.stringify({command:'play'}), '*'); }
                } else if (provider === 'youtube') {
                  var fn = {mute:'mute', unmute:'unMute', play:'playVideo', pause:'pauseVideo'}[cmd];
                  if (fn) w.postMessage(JSON.stringify({event:'command', func:fn, args:[]}), '*');
                } else if (provider === 'tiktok') {
                  var t = {mute:'mute', unmute:'unMute', play:'play', pause:'pause'}[cmd];
                  if (t) w.postMessage({'x-tiktok-player':true, type:t}, '*');
                } else if (provider === 'vimeo') {
                  if (cmd === 'mute') w.postMessage(JSON.stringify({method:'setVolume', value:0}), '*');
                  else if (cmd === 'unmute') w.postMessage(JSON.stringify({method:'setVolume', value:1}), '*');
                  else w.postMessage(JSON.stringify({method:cmd}), '*');
                } else if (provider === 'dailymotion') {
                  w.postMessage(cmd, '*');
                }
              } catch(e){}
            })();
        """.trimIndent()
    }

    /** Kept for compatibility; now just a bridge command, never a reload. */
    fun unmuteScript(provider: String): String =
        commandScript("unmute", provider) + commandScript("volume", provider) +
            commandScript("play", provider)

    fun pauseScript(provider: String): String = commandScript("pause", provider)

    /**
     * Parse one bridge payload into (event, code), or null if it is not a
     * known event. The interface is reachable from provider iframes too, so
     * input is treated as untrusted: size-capped, event allowlisted, code
     * sanitized, and it can only influence this player's own UI state.
     */
    fun parseBridgeEvent(raw: String?): Pair<String, String>? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty() || text.length > 2048) return null
        if (!text.startsWith("{")) {
            val type = text.lowercase()
            return if (type in BRIDGE_EVENTS) type to "" else null
        }
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val type = listOf("type", "event", "name")
            .firstNotNullOfOrNull { json.optString(it).takeIf { v -> v.isNotBlank() } }
            ?.lowercase() ?: return null
        if (type !in BRIDGE_EVENTS) return null
        val code = listOf("code", "errorCode", "info", "data")
            .firstNotNullOfOrNull { key -> json.opt(key)?.toString()?.takeIf { it.isNotBlank() } }
            .orEmpty()
            .filter { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
            .take(32)
        return type to code
    }

    /** Main frame may only ever be our server page or the local wrapper. */
    fun isAllowedMainFrameUrl(url: String): Boolean {
        if (url == "about:blank") return true
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", true) || uri.host != WORKER_HOST) return false
        val path = uri.path.orEmpty()
        return path == "/" || path.isEmpty() || path.startsWith("/embed/")
    }

    /** Does [url] belong to the page [strategy] loaded (stale-event guard)? */
    fun urlMatchesStrategy(url: String?, strategy: Int): Boolean {
        if (url.isNullOrBlank() || url == "about:blank") return false
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return false
        if (uri.host != WORKER_HOST) return false
        val path = uri.path.orEmpty()
        return if (strategy == STRATEGY_SERVER) path.startsWith("/embed/")
        else path == "/" || path.isEmpty()
    }
}

/** JS bridge exposed as `AndroidBridge`; one instance per page load. */
private class ReelEventBridge(
    private val generation: Int,
    private val handler: Handler,
    private val onEvent: (generation: Int, type: String, code: String) -> Unit
) {
    @JavascriptInterface
    fun onReelEvent(json: String?) {
        val (type, code) = ReelEmbedPlayer.parseBridgeEvent(json) ?: return
        handler.post { onEvent(generation, type, code) }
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
    paused: Boolean = false,
    blurEnabled: Boolean = true,
    aspectRatio: Float = 0f,
    loop: Boolean = true,
    resumeNonce: Int = 0,
    restartNonce: Int = 0,
    onEnded: () -> Unit = {},
    onPlayingChanged: (Boolean) -> Unit = {},
    /** True while the diagnostic card (Retry / Open original) is showing,
     *  so the caller can lift its gesture overlay and keep buttons tappable. */
    onFailedChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    // Provider + video id from the allowlist parser. embedUrl is tried first
    // (it always carries the id), sourceUrl second (canonical page URL).
    // Note the caller rebuilds embedUrl when mute toggles, so identity must
    // be provider+id — never the raw embedUrl — or muting would reload.
    val parsed = remember(embedUrl, sourceUrl) {
        ReelLinks.parse(embedUrl)?.takeIf { it.videoId.isNotBlank() }
            ?: ReelLinks.parse(sourceUrl)?.takeIf { it.videoId.isNotBlank() }
    }
    val effectiveProvider = parsed?.provider ?: provider.lowercase()
    val identityKey = parsed?.let { "${it.provider}:${it.videoId}" }
        ?: embedUrl.replace(Regex("([?&])(mute|muted)=[01]"), "$1$2=x")
    // Parse failure keeps the old path (local wrapper) — but only if the URL
    // is on an allowlisted provider host; anything else goes straight to
    // the diagnostic card instead of being framed.
    val localUrlAllowed = parsed != null ||
        ReelLinks.isAllowedEmbedHost(runCatching { Uri.parse(embedUrl).host }.getOrNull())
    val initialStrategy =
        if (parsed != null) ReelEmbedPlayer.STRATEGY_SERVER else ReelEmbedPlayer.STRATEGY_LOCAL

    // State holders (not delegated vars) so WebViewClient/bridge callbacks
    // captured at factory time always read/write current values.
    val strategyState = remember(identityKey) { mutableIntStateOf(initialStrategy) }
    val loadingState = remember(identityKey) { mutableStateOf(localUrlAllowed) }
    val failedState = remember(identityKey) { mutableStateOf(!localUrlAllowed) }
    val confirmedState = remember(identityKey) { mutableStateOf(false) }
    val diagState = remember(identityKey) {
        mutableStateOf(if (localUrlAllowed) "" else "local:bad-url")
    }
    val reloadTickState = remember(identityKey) { mutableIntStateOf(0) }

    val strategy by strategyState
    val loading by loadingState
    val failed by failedState
    val reloadTick by reloadTickState

    val webViewRef = remember { mutableStateOf<WebView?>(null) }
    val loadedKeyRef = remember { mutableStateOf("") }
    val generationRef = remember { mutableIntStateOf(0) }
    val handledGenerationRef = remember { mutableIntStateOf(-1) }
    val pageFinishedAtRef = remember { mutableLongStateOf(0L) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // Latest desired state for callbacks/effects without stale captures.
    val activeState = rememberUpdatedState(active)
    val preloadState = rememberUpdatedState(preload)
    val mutedState = rememberUpdatedState(muted)
    val pausedState = rememberUpdatedState(paused)
    val onPlayingChangedState = rememberUpdatedState(onPlayingChanged)
    val onEndedState = rememberUpdatedState(onEnded)

    fun recordDiag(entry: String) {
        diagState.value = listOf(diagState.value, entry)
            .filter { it.isNotBlank() }
            .joinToString(" → ")
            .take(160)
    }

    fun sendCommand(webView: WebView, command: String) {
        val script = ReelEmbedPlayer.commandScript(command, effectiveProvider)
        if (script.isNotBlank()) webView.evaluateJavascript(script, null)
    }

    /** Push the current active/preload/muted desire into the loaded page. */
    fun syncDesiredState(webView: WebView) {
        when {
            activeState.value && pausedState.value -> sendCommand(webView, "pause")
            activeState.value -> {
                if (mutedState.value) {
                    sendCommand(webView, "mute")
                } else {
                    // unMute restores the provider's remembered volume, which
                    // is often low after a muted preload; force 100% (v7.2).
                    sendCommand(webView, "unmute")
                    sendCommand(webView, "volume")
                }
                sendCommand(webView, "play")
            }
            preloadState.value -> {
                // Pre-warm: buffer silently behind the thumbnail.
                sendCommand(webView, "mute")
                sendCommand(webView, "play")
            }
            else -> sendCommand(webView, "pause")
        }
    }

    /** Advance the chain: server -> local -> diagnostic card. Once per load. */
    fun advanceOrFail(generation: Int, reason: String) {
        if (generation != generationRef.intValue) return
        if (handledGenerationRef.intValue == generation) return
        handledGenerationRef.intValue = generation
        when (strategyState.intValue) {
            ReelEmbedPlayer.STRATEGY_SERVER -> {
                recordDiag("server:$reason")
                strategyState.intValue = ReelEmbedPlayer.STRATEGY_LOCAL
                confirmedState.value = false
                failedState.value = false
                loadingState.value = true
                pageFinishedAtRef.longValue = 0L
            }
            else -> {
                recordDiag("local:$reason")
                confirmedState.value = false
                loadingState.value = false
                failedState.value = true
            }
        }
    }

    fun onBridgeEvent(generation: Int, type: String, code: String) {
        if (generation != generationRef.intValue) return
        when (type) {
            "ready", "playing" -> {
                // The only real success signal. Re-sync sound/play state in
                // case commands sent before the player was ready were lost.
                confirmedState.value = true
                loadingState.value = false
                failedState.value = false
                if (type == "playing" && activeState.value && !pausedState.value) {
                    onPlayingChangedState.value(true)
                }
                webViewRef.value?.let { syncDesiredState(it) }
            }
            "ended" -> if (activeState.value) {
                // Ended first so the caller's auto-resume logic sees the
                // ended flag before the not-playing signal arrives.
                onEndedState.value()
                onPlayingChangedState.value(false)
            }
            "error" -> advanceOrFail(generation, "error-${code.ifBlank { "?" }}")
            "paused" -> if (activeState.value) onPlayingChangedState.value(false)
            else -> Unit
        }
    }

    DisposableEffect(identityKey, reloadTick) {
        val instance = webViewRef.value
        onDispose {
            // Fallback if the factory had not run yet when this effect
            // started: destroy the current WebView only if it is still the
            // one loaded for this identity/reload generation.
            val toDestroy = instance ?: webViewRef.value?.takeIf {
                loadedKeyRef.value.startsWith("$identityKey|$reloadTick|")
            }
            toDestroy?.apply {
                stopLoading()
                loadUrl("about:blank")
                onPause()
                removeAllViews()
                destroy()
            }
            if (toDestroy != null && webViewRef.value === toDestroy) {
                webViewRef.value = null
                loadedKeyRef.value = ""
            }
        }
    }

    // Active/muted/preload changes are commands, never reloads, so buffered
    // video and playback position survive mute toggles and swipes.
    LaunchedEffect(active, muted, preload, paused, strategy, reloadTick) {
        // A neighbour that exhausted the chain while preloading gets one
        // fresh chain when the user actually swipes to it, instead of
        // landing straight on the failure card. (This effect is not keyed
        // on `failed`, so a failure while already active does not loop.)
        if (active && failedState.value && localUrlAllowed) {
            diagState.value = ""
            confirmedState.value = false
            failedState.value = false
            loadingState.value = true
            strategyState.intValue = initialStrategy
            reloadTickState.intValue += 1
            return@LaunchedEffect
        }
        val webView = webViewRef.value ?: return@LaunchedEffect
        if (loadedKeyRef.value.isBlank()) return@LaunchedEffect
        syncDesiredState(webView)
    }

    val onFailedChangedState = rememberUpdatedState(onFailedChanged)
    LaunchedEffect(failed, active) {
        onFailedChangedState.value(failed && active)
    }

    // Force-play pulse (unexpected provider pause / app resume): re-sync the
    // desired state without reloading the page.
    LaunchedEffect(resumeNonce) {
        if (resumeNonce <= 0) return@LaunchedEffect
        val webView = webViewRef.value ?: return@LaunchedEffect
        if (loadedKeyRef.value.isNotBlank()) syncDesiredState(webView)
    }

    // Restart pulse (ended with auto-scroll off): seek to 0 + play (v7.3).
    LaunchedEffect(restartNonce) {
        if (restartNonce <= 0) return@LaunchedEffect
        val webView = webViewRef.value ?: return@LaunchedEffect
        if (loadedKeyRef.value.isNotBlank() && activeState.value && !pausedState.value) {
            sendCommand(webView, "restart")
            if (!mutedState.value) sendCommand(webView, "volume")
        }
    }

    // Bridge deadline. Restarts when the page becomes active (full active
    // budget from the swipe) and when the strategy advances. onPageFinished
    // alone never succeeds, but it does buy a grace period.
    LaunchedEffect(identityKey, reloadTick, strategy, active, preload) {
        if (!localUrlAllowed) return@LaunchedEffect
        val generationAtStart = generationRef.intValue
        val timeoutMs = when {
            !active -> ReelEmbedPlayer.TIMEOUT_PRELOAD_MS
            strategy == ReelEmbedPlayer.STRATEGY_SERVER ->
                ReelEmbedPlayer.SERVER_TIMEOUT_ACTIVE_MS
            else -> ReelEmbedPlayer.LOCAL_TIMEOUT_ACTIVE_MS
        }
        val start = SystemClock.elapsedRealtime()
        while (true) {
            if (confirmedState.value || failedState.value) return@LaunchedEffect
            if (strategyState.intValue != strategy) return@LaunchedEffect
            val now = SystemClock.elapsedRealtime()
            val elapsed = now - start
            val finishedAt = pageFinishedAtRef.longValue
            val gracePending = finishedAt > 0L &&
                now - finishedAt < ReelEmbedPlayer.PAGE_FINISHED_GRACE_MS &&
                elapsed < timeoutMs + ReelEmbedPlayer.PAGE_FINISHED_GRACE_MS
            if (elapsed >= timeoutMs && !gracePending) break
            delay(250)
        }
        if (confirmedState.value || failedState.value) return@LaunchedEffect
        if (strategyState.intValue != strategy) return@LaunchedEffect
        // Local wrapper + a provider whose bridge is best-effort: a page
        // that finished with no error is revealed rather than false-failed.
        // YouTube/TikTok bridges are reliable, so silence there is failure.
        val softReveal = strategy == ReelEmbedPlayer.STRATEGY_LOCAL &&
            pageFinishedAtRef.longValue > 0L &&
            effectiveProvider !in setOf("youtube", "tiktok")
        if (softReveal) {
            recordDiag("local:unconfirmed")
            confirmedState.value = true
            loadingState.value = false
            webViewRef.value?.let { syncDesiredState(it) }
        } else {
            advanceOrFail(
                generationRef.intValue.takeIf { it != 0 } ?: generationAtStart,
                "timeout"
            )
        }
    }

    Box(modifier.background(Color.Black)) {
        key(identityKey, reloadTick) {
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
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(true)
                        settings.setSupportZoom(false)
                        settings.builtInZoomControls = false
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode =
                            WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            settings.safeBrowsingEnabled = true
                        }
                        // Drop the "; wv" WebView marker: TikTok/YouTube treat
                        // plain Chrome-mobile UA as a normal browser embed.
                        settings.userAgentString = settings.userAgentString
                            .replace("; wv", "")
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(
                                view: WebView, isDialog: Boolean, isUserGesture: Boolean,
                                resultMsg: android.os.Message
                            ): Boolean {
                                // Provider logo/title/"watch on" links open
                                // the real app/site where like/comment live.
                                val target = sourceUrl.ifBlank { view.url.orEmpty() }
                                if (target.startsWith("https://")) {
                                    runCatching {
                                        view.context.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(target)
                                            )
                                        )
                                    }
                                }
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(
                                view: WebView,
                                url: String?,
                                favicon: Bitmap?
                            ) {
                                if (ReelEmbedPlayer.urlMatchesStrategy(
                                        url, strategyState.intValue
                                    ) && !confirmedState.value
                                ) {
                                    loadingState.value = true
                                }
                            }

                            override fun onPageFinished(view: WebView, url: String?) {
                                if (!ReelEmbedPlayer.urlMatchesStrategy(
                                        url, strategyState.intValue
                                    )
                                ) return
                                // Finished != playing. Record it for the grace
                                // period and re-sync commands; the thumbnail
                                // stays until a bridge ready/playing event.
                                pageFinishedAtRef.longValue =
                                    SystemClock.elapsedRealtime()
                                syncDesiredState(view)
                            }

                            override fun onReceivedError(
                                view: WebView,
                                request: WebResourceRequest,
                                error: WebResourceError
                            ) {
                                if (!request.isForMainFrame) return
                                if (!ReelEmbedPlayer.urlMatchesStrategy(
                                        request.url.toString(), strategyState.intValue
                                    )
                                ) return
                                advanceOrFail(
                                    generationRef.intValue,
                                    "net${error.errorCode}"
                                )
                            }

                            override fun onReceivedHttpError(
                                view: WebView,
                                request: WebResourceRequest,
                                errorResponse: WebResourceResponse
                            ) {
                                if (!request.isForMainFrame) return
                                if (errorResponse.statusCode < 400) return
                                if (!ReelEmbedPlayer.urlMatchesStrategy(
                                        request.url.toString(), strategyState.intValue
                                    )
                                ) return
                                advanceOrFail(
                                    generationRef.intValue,
                                    "http-${errorResponse.statusCode}"
                                )
                            }

                            override fun onReceivedSslError(
                                view: WebView,
                                handler: SslErrorHandler,
                                error: SslError
                            ) {
                                handler.cancel()
                                advanceOrFail(generationRef.intValue, "ssl")
                            }

                            override fun onRenderProcessGone(
                                view: WebView,
                                detail: RenderProcessGoneDetail
                            ): Boolean {
                                recordDiag(
                                    if (strategyState.intValue ==
                                        ReelEmbedPlayer.STRATEGY_SERVER
                                    ) "server:renderer-gone" else "local:renderer-gone"
                                )
                                confirmedState.value = false
                                loadingState.value = false
                                failedState.value = true
                                if (webViewRef.value === view) {
                                    webViewRef.value = null
                                    loadedKeyRef.value = ""
                                }
                                // Retry recreates the WebView (reloadTick key).
                                return true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView,
                                request: WebResourceRequest
                            ): Boolean {
                                val url = request.url.toString()
                                if (url == "about:blank") return false
                                if (request.isForMainFrame) {
                                    if (ReelEmbedPlayer.isAllowedMainFrameUrl(url)) return false
                                    // Provider navigation (title/logo/watch-on):
                                    // hand to the real app/browser, never dead.
                                    if (url.startsWith("https://")) {
                                        runCatching {
                                            view.context.startActivity(
                                                android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse(url)
                                                )
                                            )
                                        }
                                    }
                                    return true
                                }
                                // Subframes: provider player iframes (and our
                                // own origin) only.
                                val uri = request.url
                                return !(uri.scheme.equals("https", true) &&
                                    (uri.host == ReelEmbedPlayer.WORKER_HOST ||
                                        ReelLinks.isAllowedEmbedHost(uri.host)))
                            }
                        }
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { webView ->
                    webViewRef.value = webView
                    val loadKey = "$identityKey|$reloadTick|$strategy|" +
                        "${if (blurEnabled) 1 else 0}|${if (loop) 1 else 0}|" +
                        String.format(java.util.Locale.US, "%.3f", aspectRatio)
                    if (loadedKeyRef.value != loadKey && localUrlAllowed) {
                        loadedKeyRef.value = loadKey
                        generationRef.intValue += 1
                        val generation = generationRef.intValue
                        pageFinishedAtRef.longValue = 0L
                        // A preloading neighbour always starts muted so it can
                        // buffer silently; the active page uses the user's
                        // sound choice (on by default).
                        val initialMuted = if (preload && !active) true else muted
                        webView.removeJavascriptInterface("AndroidBridge")
                        webView.addJavascriptInterface(
                            ReelEventBridge(generation, mainHandler) { gen, type, code ->
                                onBridgeEvent(gen, type, code)
                            },
                            "AndroidBridge"
                        )
                        when {
                            strategy == ReelEmbedPlayer.STRATEGY_SERVER && parsed != null -> {
                                val url = ReelEmbedPlayer.serverPageUrl(
                                    parsed.provider, parsed.videoId,
                                    initialMuted, thumbnailUrl,
                                    blur = blurEnabled, aspectRatio = aspectRatio, loop = loop
                                )
                                if (url.isNotBlank()) webView.loadUrl(url)
                                else advanceOrFail(generation, "bad-url")
                            }
                            else -> {
                                // Rebuild from the allowlist when possible so
                                // the mute param is exact; parse-failure path
                                // frames the caller's URL with mute patched.
                                var frameUrl = parsed?.let {
                                    ReelLinks.embedUrl(it.provider, it.videoId, initialMuted)
                                }?.takeIf { it.isNotBlank() } ?: embedUrl
                                    .replace("mute=0", "mute=${if (initialMuted) 1 else 0}")
                                    .replace("mute=1", "mute=${if (initialMuted) 1 else 0}")
                                    .replace("muted=0", "muted=${if (initialMuted) 1 else 0}")
                                    .replace("muted=1", "muted=${if (initialMuted) 1 else 0}")
                                // Player-API opt-ins so the wrapper bridge can
                                // hear Vimeo/Dailymotion events.
                                if (effectiveProvider == "youtube" && loop && "loop=" !in frameUrl && parsed != null) {
                                    frameUrl += (if ("?" in frameUrl) "&" else "?") +
                                        "loop=1&playlist=${parsed.videoId}"
                                }
                                frameUrl = when (effectiveProvider) {
                                    "vimeo" -> if ("api=" in frameUrl) frameUrl
                                        else frameUrl + (if ("?" in frameUrl) "&" else "?") + "api=1"
                                    "dailymotion" -> if ("api=" in frameUrl) frameUrl
                                        else frameUrl + (if ("?" in frameUrl) "&" else "?") +
                                            "api=postMessage"
                                    else -> frameUrl
                                }
                                webView.loadDataWithBaseURL(
                                    ReelEmbedPlayer.EMBED_ORIGIN,
                                    ReelEmbedPlayer.wrapperHtml(frameUrl, effectiveProvider),
                                    "text/html",
                                    "UTF-8",
                                    null
                                )
                            }
                        }
                    }
                }
            )
        }

        // Once the page finished, a playing-but-unconfirmed embed must stay
        // touchable: thumbnail becomes visual-only via alpha after grace.
        var thumbGraceOver by remember(identityKey) { mutableStateOf(false) }
        LaunchedEffect(loading, identityKey) {
            if (loading) {
                thumbGraceOver = false
                kotlinx.coroutines.delay(6000)
                thumbGraceOver = true
            }
        }
        val showThumbnail = (failed || (preload && !active) || (loading && !thumbGraceOver)) &&
            thumbnailUrl.isNotBlank()
        if (showThumbnail) {
            AsyncImage(
                model = thumbnailUrl,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .35f)))
        } else if (loading || failed) {
            // No thumbnail available: still never a plain black screen.
            Box(Modifier.fillMaxSize().background(Color(0xFF161616)))
        }

        // While the fallback strategy loads, show why we are here so a
        // screenshot mid-load is already diagnostic.
        if (loading && active && diagState.value.isNotBlank()) {
            Text(
                text = "${effectiveProvider.ifBlank { "embed" }} • ${diagState.value}",
                color = Color.White.copy(alpha = .65f),
                fontSize = 10.sp,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(12.dp)
                    .background(Color.Black.copy(alpha = .45f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        when {
            failed && active -> Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.PlayArrow, null,
                    tint = Color.White, modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    "ভিডিও লোড হয়নি • Video could not load",
                    color = Color.White, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    "Net check করে আবার চেষ্টা করুন, অথবা original-এ খুলুন।",
                    color = Color.White.copy(alpha = .75f), fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                // Diagnostic line: provider + how each strategy failed,
                // e.g. "tiktok • server:timeout → local:error-153".
                Text(
                    text = "${effectiveProvider.ifBlank { "embed" }} • " +
                        diagState.value.ifBlank { "unknown" },
                    color = Color.White.copy(alpha = .55f), fontSize = 11.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(14.dp))
                Button(onClick = {
                    // Retry restarts the whole chain in a fresh WebView.
                    diagState.value = ""
                    confirmedState.value = false
                    failedState.value = false
                    loadingState.value = true
                    strategyState.intValue = initialStrategy
                    reloadTickState.intValue += 1
                }) {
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
            loading && active -> Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = Color.White,
                    modifier = Modifier.size(44.dp)
                )
                if (strategy == ReelEmbedPlayer.STRATEGY_LOCAL &&
                    diagState.value.isNotBlank()
                ) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Fallback player…",
                        color = Color.White.copy(alpha = .8f), fontSize = 12.sp
                    )
                }
            }
        }
    }
}
