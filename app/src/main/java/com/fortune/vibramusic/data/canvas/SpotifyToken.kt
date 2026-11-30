package com.fortune.vibramusic.data.canvas

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import com.fortune.vibramusic.data.DebugLog as Log
import com.fortune.vibramusic.data.Http
import com.fortune.vibramusic.data.settings.AppSettings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import android.util.Base64

/**
 * The bearer token behind Spotify's own web player, minted from the
 * listener's session cookie ([AppSettings.spotifySpdcToken]) rather than an
 * app credential — there is no public API for a track's Canvas, so this walks
 * the same door the web player itself uses to fetch one.
 *
 * Call [init] once at process start, same as [CanvasCache] and the other
 * app-scoped singletons — the WebView harvest below needs a [Context] and
 * none of the suspend call chain that reaches [accessToken] has one to hand.
 */
/** The canvas harvest may only run on Spotify's own player hosts. */
internal fun isAllowedSpotifyWebUrl(url: String?): Boolean {
    val host = runCatching { java.net.URI(url ?: return false).host?.lowercase() }.getOrNull() ?: return false
    return host == "open.spotify.com" || host == "accounts.spotify.com" || host.endsWith(".spotify.com")
}

internal object SpotifyToken {

    private const val TAG = "SpotifyToken"
    private const val BRIDGE_NAME = "VibraMusicSpotifyTokenBridge"
    private const val HARVEST_TIMEOUT_MS = 20_000L
    private const val DEFAULT_TOKEN_LIFETIME_MS = 3_600_000L

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val harvestMutex = Mutex()

    @Volatile private var appContext: Context? = null

    @Volatile private var cachedAccessToken: String? = null
    @Volatile private var accessTokenExpiresAtMs = 0L
    @Volatile private var cachedClientId: String? = null

    @Volatile private var cachedSession: SessionInfo? = null
    @Volatile private var cachedClientToken: String? = null
    @Volatile private var clientTokenExpiresAtMs = 0L

    private data class SessionInfo(val clientVersion: String, val deviceId: String)
    private data class HarvestedToken(val token: String, val expiresAt: Long, val clientId: String?)

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Pre-warms the token asynchronously in the background when Canvas is active on an allowed connection. */
    fun warmUp() {
        CoroutineScope(Dispatchers.IO).launch {
            delay(10_000L)
            if (!AppSettings.animatedCanvas.value || AppSettings.disableSpotifyCanvas.value) return@launch
            if (AppSettings.meteredConnection.value == true && !AppSettings.canvasOverCellular.value) return@launch
            if (AppSettings.spotifySpdcToken.value.isBlank()) return@launch
            runCatching { accessToken() }
        }
    }

    @Volatile private var lastCookie: String? = null

    fun invalidate() {
        cachedAccessToken = null
        accessTokenExpiresAtMs = 0L
        cachedClientId = null
        cachedClientToken = null
        clientTokenExpiresAtMs = 0L
        lastCookie = null
    }

    /**
     * The current bearer token, or null when there is no cookie to mint one
     * from, [init] was never called, or the harvest failed. Cached until
     * shortly before it expires so a skip through a queue doesn't pay for
     * this per track.
     *
     * Minted by loading the real web player in an offscreen WebView with the
     * listener's cookie applied and reading the token it mints for itself —
     * see [harvestViaWebView] for why signing the request ourselves isn't
     * enough.
     */
    /**
     * The bearer token for the user's personal signed-in Spotify account.
     * Returns null if the user has not signed in to Spotify.
     */
    suspend fun userAccessToken(): String? {
        val userCookie = AppSettings.spotifySpdcToken.value.trim()
        val builtIn = TokenProvider.getSpdcToken()
        if (userCookie.isBlank() || (builtIn != null && userCookie == builtIn)) return null
        return getOrHarvestToken(userCookie, isUserCookie = true)
    }

    /**
     * The current bearer token for Canvas, or null when there is no cookie to mint one
     * from, [init] was never called, or the harvest failed.
     * Uses the user's personal session cookie if set, or falls back to the built-in service.
     */
    suspend fun accessToken(): String? {
        val userCookie = AppSettings.spotifySpdcToken.value.trim()
        val builtIn = TokenProvider.getSpdcToken()
        val isUser = userCookie.isNotBlank() && (builtIn == null || userCookie != builtIn)
        val cookie = if (isUser) userCookie else builtIn
        if (cookie.isNullOrBlank()) return null
        return getOrHarvestToken(cookie, isUserCookie = isUser)
    }

    private suspend fun getOrHarvestToken(cookie: String, isUserCookie: Boolean): String? {
        val now = System.currentTimeMillis()
        if (cookie != lastCookie) {
            invalidate()
            lastCookie = cookie
        } else {
            cachedAccessToken?.let { if (now < accessTokenExpiresAtMs - 30_000) return it }
        }

        return harvestMutex.withLock {
            val stillNow = System.currentTimeMillis()
            if (cookie == lastCookie) {
                cachedAccessToken?.let { if (stillNow < accessTokenExpiresAtMs - 30_000) return@withLock it }
            } else {
                invalidate()
                lastCookie = cookie
            }

            val context = appContext
            if (context == null) {
                Log.w(TAG, "SpotifyToken.init was never called; no context for the harvest")
                return@withLock null
            }

            val harvested = withContext(Dispatchers.Main) { harvestViaWebView(context, cookie, isUserCookie) }
            if (harvested == null) {
                Log.w(TAG, "token harvest failed or timed out")
                return@withLock null
            }

            cachedAccessToken = harvested.token
            accessTokenExpiresAtMs = harvested.expiresAt
            harvested.clientId?.let { cachedClientId = it }
            Log.d(TAG, "harvested access token, good until ${java.util.Date(harvested.expiresAt)}")
            harvested.token
        }
    }

    /**
     * Spotify retired the endpoint this used to hit directly with a signed
     * request; its replacement (`/api/token`) checks a TOTP the web player
     * computes from a secret buried in its own JS bundle. That part is
     * reproducible — the secret is short-lived but published — and doing so
     * does get a 200 back with a token. What it doesn't get back is a token
     * anything downstream honours: api.spotify.com and spclient both turn a
     * forged one away with a 429 that reads exactly like rate limiting, right
     * up until it fires on the very first request of a session. So rather
     * than sign the request ourselves, this loads open.spotify.com for real
     * in an offscreen WebView with the cookie applied, and reads the token
     * the page mints for itself by hooking fetch/XHR before its own bundle
     * runs.
     */
    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun harvestViaWebView(context: Context, cookie: String, isUserCookie: Boolean): HarvestedToken? {
        val cleanCookie = if (cookie.contains("sp_dc=")) {
            cookie.split(";")
                .map { it.trim() }
                .firstOrNull { it.startsWith("sp_dc=", ignoreCase = true) }
                ?.substringAfter("=")
                ?.trim('"', '\'', ';', ' ')
                ?: cookie.trim().trim('"', '\'', ';', ' ')
        } else {
            cookie.substringBefore(";").trim('"', '\'', ';', ' ')
        }
        if (cleanCookie.isBlank()) {
            Log.w(TAG, "empty cleanCookie for token harvest")
            return null
        }

        val deferred = CompletableDeferred<HarvestedToken?>()
        val pageUrl = java.util.concurrent.atomic.AtomicReference<String?>(null)

        var webView: WebView? = null
        return try {
            val cookieManager = CookieManager.getInstance().apply {
                setAcceptCookie(true)
                setCookie("https://open.spotify.com", "sp_dc=$cleanCookie; Domain=.spotify.com; Path=/; Secure")
                setCookie("https://open.spotify.com/", "sp_dc=$cleanCookie; Domain=.spotify.com; Path=/; Secure")
                setCookie("https://accounts.spotify.com", "sp_dc=$cleanCookie; Domain=.spotify.com; Path=/; Secure")
                setCookie("https://accounts.spotify.com/", "sp_dc=$cleanCookie; Domain=.spotify.com; Path=/; Secure")
                flush()
            }

            webView = WebView(context).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(1, 1)
                visibility = android.view.View.VISIBLE
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.databaseEnabled = true
                settings.userAgentString = CANVAS_UA
                cookieManager.setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(TokenBridge(deferred) { pageUrl.get() }, BRIDGE_NAME)

                webViewClient = object : WebViewClient() {
                    @Deprecated("Deprecated in Java")
                    override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean =
                        !isAllowedSpotifyWebUrl(url)

                    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        pageUrl.set(url)
                        view.evaluateJavascript(HOOK_SCRIPT, null)
                    }

                    override fun onPageFinished(view: WebView, url: String?) {
                        super.onPageFinished(view, url)
                        pageUrl.set(url)
                        // Re-assert in case the player navigated client-side
                        // after the onPageStarted injection ran.
                        view.evaluateJavascript(HOOK_SCRIPT, null)
                    }

                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?,
                    ): Boolean {
                        Log.w(TAG, "WebView render process gone during Spotify token harvest (didCrash=${detail?.didCrash()})")
                        if (!deferred.isCompleted) deferred.complete(null)
                        return true
                    }
                }
                loadUrl("https://open.spotify.com/")
            }

            withTimeoutOrNull(HARVEST_TIMEOUT_MS) { deferred.await() }
        } catch (e: Throwable) {
            Log.w(TAG, "token harvest threw: ${e.message}")
            null
        } finally {
            runCatching {
                webView?.removeJavascriptInterface(BRIDGE_NAME)
                webView?.stopLoading()
                webView?.destroy()
            }
            if (!isUserCookie) {
                // Ensure the built-in fallback cookie NEVER lingers in CookieManager,
                // so user login WebViews are never auto-logged into the built-in account.
                runCatching {
                    val cm = CookieManager.getInstance()
                    val urls = listOf("https://open.spotify.com/", "https://accounts.spotify.com/", "https://spotify.com/")
                    for (u in urls) {
                        cm.setCookie(u, "sp_dc=; Domain=.spotify.com; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT")
                        cm.setCookie(u, "sp_dc=; Path=/; Max-Age=0; Expires=Thu, 01 Jan 1970 00:00:00 GMT")
                    }
                    cm.flush()
                }
            }
        }
    }

    /** Receives raw `/api/token` response bodies from the hooked page. */
    private class TokenBridge(
        private val deferred: CompletableDeferred<HarvestedToken?>,
        private val pageUrl: () -> String?,
    ) {
        @JavascriptInterface
        fun onTokenPayload(payload: String?) {
            if (payload.isNullOrBlank() || deferred.isCompleted) return
            // A page that navigated off Spotify must not be able to feed the
            // bridge a token, even if it can reach the injected interface.
            if (!isAllowedSpotifyWebUrl(pageUrl())) return
            runCatching {
                val element = json.parseToJsonElement(payload)
                val root = runCatching { element.jsonObject }.getOrNull() ?: return
                val token = root["accessToken"]?.jsonPrimitive?.contentOrNull
                    ?: root["token"]?.jsonPrimitive?.contentOrNull
                    ?: root["data"]?.let { runCatching { it.jsonObject["accessToken"]?.jsonPrimitive?.contentOrNull }.getOrNull() }
                val anonymous = root["isAnonymous"]?.jsonPrimitive?.contentOrNull
                    ?.toBooleanStrictOrNull() ?: false
                // The player also mints an anonymous token before the cookie
                // takes effect; that one can't read canvases, so keep waiting
                // for the logged-in one.
                if (token.isNullOrBlank() || anonymous) return
                val expMs = root["accessTokenExpirationTimestampMs"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
                if (expMs != null && expMs <= System.currentTimeMillis() + 30_000L) {
                    // Expired token from web storage; do not complete deferred, wait for fresh network fetch
                    return
                }
                val expiresAt = expMs ?: (System.currentTimeMillis() + DEFAULT_TOKEN_LIFETIME_MS)
                val clientId = root["clientId"]?.jsonPrimitive?.contentOrNull
                deferred.complete(HarvestedToken(token, expiresAt, clientId))
            }
        }
    }

    private val HOOK_SCRIPT = """
        (function () {
          try {
            Object.defineProperty(document, 'hidden', { value: false, writable: false });
            Object.defineProperty(document, 'visibilityState', { value: 'visible', writable: false });
          } catch (e) {}

          var report = function (body) {
            try { $BRIDGE_NAME.onTokenPayload(body); } catch (e) {}
          };

          try {
            for (var i = 0; i < localStorage.length; i++) {
              var k = localStorage.key(i);
              var v = localStorage.getItem(k);
              if (v && v.indexOf('accessToken') !== -1) { report(v); }
            }
            for (var j = 0; j < sessionStorage.length; j++) {
              var sk = sessionStorage.key(j);
              var sv = sessionStorage.getItem(sk);
              if (sv && sv.indexOf('accessToken') !== -1) { report(sv); }
            }
          } catch (e) {}

          if (window.__sirenTokenHook) return;
          window.__sirenTokenHook = true;

          var isToken = function (u) {
            try {
              var s = String(u);
              return s.indexOf('/token') !== -1 || s.indexOf('access_token') !== -1 || s.indexOf('/get_access_token') !== -1;
            } catch (e) { return false; }
          };

          var origFetch = window.fetch;
          if (origFetch) {
            window.fetch = function (input, init) {
              var url = (input && input.url) ? input.url : input;
              var result = origFetch.apply(this, arguments);
              if (isToken(url)) {
                try {
                  result.then(function (res) {
                    res.clone().text().then(report).catch(function () {});
                  }).catch(function () {});
                } catch (e) {}
              }
              return result;
            };
          }

          var origOpen = XMLHttpRequest.prototype.open;
          XMLHttpRequest.prototype.open = function (method, url) {
            this.__sirenUrl = url;
            return origOpen.apply(this, arguments);
          };

          var origSend = XMLHttpRequest.prototype.send;
          XMLHttpRequest.prototype.send = function () {
            var xhr = this;
            try {
              xhr.addEventListener('load', function () {
                if (isToken(xhr.__sirenUrl)) {
                  try { report(xhr.responseText); } catch (e) {}
                }
              });
            } catch (e) {}
            return origSend.apply(this, arguments);
          };
        })();
    """.trimIndent()

    /**
     * The second header these endpoints have started demanding alongside the
     * bearer token — api.spotify.com and spclient both turn away a request
     * that only carries [accessToken] with a 429. Best-effort: a caller with
     * no client token just sends the bearer alone and takes whatever the
     * endpoint does with that. Requires [accessToken] to have already
     * succeeded once, since the client id it needs comes off that response.
     */
    @Synchronized
    fun clientToken(): String? {
        val now = System.currentTimeMillis()
        cachedClientToken?.let { if (now < clientTokenExpiresAtMs - 30_000) return it }

        val clientId = cachedClientId
        if (clientId == null) {
            Log.w(TAG, "no client id yet (access token not minted); skipping client token")
            return null
        }
        val session = session() ?: return null

        val payload = buildJsonObject {
            putJsonObject("client_data") {
                put("client_version", session.clientVersion)
                put("client_id", clientId)
                putJsonObject("js_sdk_data") {
                    put("device_brand", "unknown")
                    put("device_model", "unknown")
                    put("os", "android")
                    put("os_version", android.os.Build.VERSION.RELEASE.orEmpty())
                    put("device_id", session.deviceId)
                    put("device_type", "smartphone")
                }
            }
        }

        // The ByteArray overload, deliberately: the String overload of
        // toRequestBody rewrites a charset-less MediaType to
        // "application/json; charset=utf-8", and clienttoken 400s on that
        // exact header rather than the bare "application/json" the real web
        // player sends.
        val request = Request.Builder()
            .url("https://clienttoken.spotify.com/v1/clienttoken")
            .post(payload.toString().toByteArray(Charsets.UTF_8).toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json")
            .header("User-Agent", CANVAS_UA)
            .build()

        var lastCode = -1
        val body = runCatching {
            Http.client.newCall(request).execute().use { response ->
                lastCode = response.code
                if (response.isSuccessful) response.body?.string() else null
            }
        }.onFailure { Log.w(TAG, "client-token request threw: ${it.message}") }.getOrNull()
        if (body == null) {
            Log.w(TAG, "client-token request failed, http $lastCode")
            return null
        }

        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull()
        if (root == null) {
            Log.w(TAG, "client-token response wasn't JSON")
            return null
        }
        val responseType = root["response_type"]?.jsonPrimitive?.contentOrNull
        if (responseType != "RESPONSE_GRANTED_TOKEN_RESPONSE") {
            Log.w(TAG, "client-token request rejected: $responseType")
            return null
        }
        val granted = root["granted_token"]?.jsonObject
        val token = granted?.get("token")?.jsonPrimitive?.contentOrNull
        if (token == null) {
            Log.w(TAG, "client-token response had no granted_token.token")
            return null
        }
        val ttlSeconds = granted["expires_after_seconds"]?.jsonPrimitive?.contentOrNull
            ?.toLongOrNull() ?: 3600L

        cachedClientToken = token
        clientTokenExpiresAtMs = now + ttlSeconds * 1000
        Log.d(TAG, "minted client token, good for ${ttlSeconds}s")
        return token
    }

    /**
     * [SessionInfo.clientVersion] and [SessionInfo.deviceId] both come off the
     * plain, unauthenticated web player page — the client version from a JSON
     * blob it embeds for itself, the device id from the `sp_t` cookie it hands
     * out to every visitor. Fetched once and held for the process: neither
     * changes inside a session.
     */
    private fun session(): SessionInfo? {
        cachedSession?.let { return it }

        val request = Request.Builder()
            .url("https://open.spotify.com")
            .header("User-Agent", CANVAS_UA)
            .build()
        val (html, deviceId) = runCatching {
            Http.client.newCall(request).execute().use { response ->
                val body = response.body?.string()
                val spT = response.headers("Set-Cookie").firstNotNullOfOrNull { header ->
                    Regex("""sp_t=([^;]+)""").find(header)?.groupValues?.get(1)
                }
                body to spT
            }
        }.getOrNull() ?: (null to null)
        if (html == null) {
            Log.w(TAG, "couldn't load the web player page for session info")
            return null
        }

        val configB64 = Regex("""<script id="appServerConfig" type="text/plain">([^<]+)</script>""")
            .find(html)?.groupValues?.get(1)
        if (configB64 == null) {
            Log.w(TAG, "web player page had no appServerConfig block")
            return null
        }
        val clientVersion = runCatching {
            val configJson = String(Base64.decode(configB64, Base64.DEFAULT), Charsets.UTF_8)
            json.parseToJsonElement(configJson).jsonObject["clientVersion"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
        if (clientVersion == null) {
            Log.w(TAG, "appServerConfig had no clientVersion")
            return null
        }

        val session = SessionInfo(clientVersion, deviceId ?: java.util.UUID.randomUUID().toString())
        cachedSession = session
        return session
    }
}
