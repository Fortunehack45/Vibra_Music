package com.fortune.vibramusic.data.sources.module

import android.util.Log
import com.fortune.vibramusic.data.TrackLog
import com.fortune.vibramusic.data.sources.readBounded
import com.dokar.quickjs.QuickJs
import com.dokar.quickjs.binding.AsyncFunctionBinding
import com.dokar.quickjs.binding.FunctionBinding
import com.dokar.quickjs.binding.define
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import java.util.Locale

/**
 * Sandboxed QuickJS engine pool for executing module JS.
 *
 * Modules commonly stash session/auth state in top-level variables set up
 * once at load time (e.g. an eager token pre-fetch). The old one-shot
 * executor re-evaluated the whole script on every function call, so that
 * state never survived from `searchTracks()` to `getStreamUrl()` — each
 * ran in its own throwaway VM. Keeping one engine alive per loaded module,
 * reused across calls, is what a normal module host does and what these
 * modules assume. LRU-capped at [MAX_MODULES]; least-recently-used is
 * evicted to make room rather than refusing to load past the cap.
 */
internal object QuickJsExecutor {

    private const val TAG = "Vibra Music"

    private const val MAX_MODULES = 12
    private const val ENGINES_PER_MODULE = 3

    private class Pool(val jsCode: String, val fetchBase: String) {
        val free = Channel<QuickJs>(Channel.UNLIMITED)
        val lock = Mutex()
        var started = 0
        val made = mutableListOf<QuickJs>()
        val inUse = java.util.concurrent.atomic.AtomicInteger()
    }

    /** Whether [moduleId] still has a live pool, i.e. hasn't been evicted. */
    fun isLoaded(moduleId: String): Boolean =
        synchronized(engineLock) { pools.containsKey(moduleId) }

    /**
     * The module fetch client. Redirects are *not* followed here: OkHttp's
     * default would chase a public URL's 302 to `http://192.168.1.1/` (and
     * downgrade to plain HTTP on the way) before [fetchUrlSync]'s policy check
     * ever saw it. That loop follows them by hand instead.
     */
    private val syncHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /** Remote modules: every resolved address is checked; private ones are refused. */
    private val remoteModuleClient by lazy {
        syncHttpClient.newBuilder().dns(SandboxDns(allowPrivate = false)).build()
    }

    /** Modules served from a private literal or localhost keep LAN access; link-local is still refused. */
    private val localModuleClient by lazy {
        syncHttpClient.newBuilder().dns(SandboxDns(allowPrivate = true)).build()
    }

    private fun clientFor(fetchBase: String): OkHttpClient =
        if (ModuleSandboxPolicy.baseAllowsPrivate(fetchBase)) localModuleClient else remoteModuleClient

    private val engineLock = Any()

    internal fun evictionVictims(
        lruOrder: List<String>,
        inUse: (String) -> Int,
        excess: Int,
    ): List<String> {
        if (excess <= 0) return emptyList()
        return lruOrder.filter { inUse(it) == 0 }.take(excess)
    }

    /** LRU map: access-ordered so the oldest-used entry is first. */
    private val pools = LinkedHashMap<String, Pool>(16, 0.75f, true)

    // ── Load ─────────────────────────────────────────────────────────────

    suspend fun loadModule(moduleId: String, jsCode: String, fetchBase: String = ""): Result<Unit> {
        val evicted = synchronized(engineLock) {
            if (pools.containsKey(moduleId)) {
                TrackLog.d(TAG, "QuickJsExecutor.loadModule($moduleId) — ENGINE CACHE HIT")
                return Result.success(Unit)
            }
            buildList {
                if (pools.size >= MAX_MODULES) {
                    val victims = evictionVictims(
                        lruOrder = pools.keys.toList(),
                        inUse = { id -> pools[id]?.inUse?.get() ?: 0 },
                        excess = pools.size - MAX_MODULES + 1,
                    )
                    victims.forEach { id ->
                        TrackLog.d(TAG, "  Evicting LRU module engine: $id")
                        pools.remove(id)?.let { addAll(it.made) }
                    }
                }
            }
        }
        evicted.forEach { runCatching { it.close() } }

        TrackLog.d(TAG, "QuickJsExecutor.loadModule($moduleId) fetchBase=$fetchBase jsCodeLength=${jsCode.length}")
        return withContext(Dispatchers.Default) {
            runCatching { newEngine(jsCode, fetchBase) }
                .onSuccess { qjs ->
                    val pool = Pool(jsCode, fetchBase)
                    pool.started = 1
                    pool.made += qjs
                    pool.free.trySend(qjs)
                    synchronized(engineLock) { pools[moduleId] = pool }
                }
                .onFailure { TrackLog.e(TAG, "  ✗ loadModule FAILED for $moduleId: ${it.message}", it) }
                .map { }
        }
    }

    /** A fresh interpreter with [jsCode] evaluated into it, or a throw saying why not. */
    private suspend fun newEngine(jsCode: String, fetchBase: String): QuickJs {
        val qjs = QuickJs.create(Dispatchers.Default)
        qjs.maxStackSize = 512 * 1024L
        qjs.memoryLimit = ModuleSandboxPolicy.MEMORY_LIMIT_BYTES
        qjs.evaluationTimeoutMillis = ModuleSandboxPolicy.EVALUATION_TIMEOUT_MS
        try {
            bindConsole(qjs)
            bindAsyncFetch(qjs, fetchBase)

            qjs.evaluate<String>(POLYFILLS)
            val cleanCode = preprocessModuleCode(jsCode)

            qjs.evaluate<String>(
                """
                var __spine_iife_error = null;
                var __spine_mod = (function() {
                    try {
                        var module = { exports: {} };
                        var exports = module.exports;
                        var self = {};
                        $cleanCode
                        if (module.exports && (module.exports.searchTracks || module.exports.getTrackStreamUrl)) {
                            return module.exports;
                        }
                        return {};
                    } catch(e) {
                        __spine_iife_error = e && e.message ? e.message : String(e);
                        return {};
                    }
                })();
                'ok'
                """.trimIndent()
            )

            val iifeError = qjs.evaluate<String>("__spine_iife_error || 'none'")
            if (iifeError != "none") throw IllegalStateException("Module init error: $iifeError")

            val keys = qjs.evaluate<String>("Object.keys(__spine_mod).join(', ')")
            TrackLog.d(TAG, "  Module exports: [$keys]")
            return qjs
        } catch (e: Throwable) {
            qjs.close()
            throw e
        }
    }

    // ── Pool ─────────────────────────────────────────────────────────────

    private suspend fun acquire(moduleId: String, pool: Pool): QuickJs {
        pool.free.tryReceive().getOrNull()?.let { return it }

        val mine = pool.lock.withLock {
            if (pool.started >= ENGINES_PER_MODULE) return@withLock false
            pool.started++
            true
        }
        if (!mine) return pool.free.receive()

        return try {
            newEngine(pool.jsCode, pool.fetchBase).also { fresh ->
                pool.lock.withLock { pool.made += fresh }
            }
        } catch (e: Throwable) {
            pool.lock.withLock { pool.started-- }
            throw e
        }
    }

    // ── Call ─────────────────────────────────────────────────────────────

    suspend fun callExport(moduleId: String, functionName: String, args: List<String>): Result<String> {
        val pool = synchronized(engineLock) { pools[moduleId] }
            ?: return Result.failure(IllegalStateException("Module $moduleId is not loaded"))

        TrackLog.d(TAG, "QuickJsExecutor.callExport($moduleId, $functionName) args=$args")
        return withContext(Dispatchers.Default) {
            val qjs = try {
                acquire(moduleId, pool)
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                return@withContext Result.failure(e)
            }
            pool.inUse.incrementAndGet()
            val cancellation = kotlinx.coroutines.currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause is kotlinx.coroutines.CancellationException) {
                    runCatching { qjs.interruptEvaluation() }
                }
            }
            try {
                callOn(qjs, moduleId, functionName, args)
            } finally {
                cancellation?.dispose()
                pool.inUse.decrementAndGet()
                pool.free.trySend(qjs)
            }
        }
    }

    private suspend fun callOn(
        qjs: QuickJs,
        moduleId: String,
        functionName: String,
        args: List<String>,
    ): Result<String> =
        run {
            runCatching {
                val hasFn = qjs.evaluate<String>("typeof __spine_mod['$functionName']")
                if (hasFn != "function") {
                    throw IllegalStateException("$functionName is not a function on module $moduleId")
                }

                val argsStr = args.joinToString(",")

                qjs.evaluate<String>(
                    """
                    var __spine_resolved_json = undefined;
                    (async function() {
                        var __fn = __spine_mod['$functionName'];
                        if (!__fn) {
                            __spine_resolved_json = JSON.stringify({ error: '$functionName not found' });
                            return;
                        }
                        try {
                            var r = await __fn($argsStr);
                            __spine_resolved_json = typeof r === 'string' ? r : JSON.stringify(r);
                        } catch(e) {
                            __spine_resolved_json = JSON.stringify({ error: e && e.message ? e.message : String(e) });
                        }
                    })();
                    """.trimIndent()
                )

                val rawResult = qjs.evaluate<String>("__spine_resolved_json")
                TrackLog.d(TAG, "  callExport result (${rawResult.length} chars): ${rawResult.take(500)}")
                rawResult
            }.onFailure { failure ->
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                TrackLog.e(TAG, "  ✗ callExport FAILED for $moduleId.$functionName: ${failure.message}", failure)
            }
        }

    // ── Unload ───────────────────────────────────────────────────────────

    fun unload(moduleId: String) {
        val closing = synchronized(engineLock) { pools.remove(moduleId) }?.made.orEmpty()
        closing.forEach { runCatching { it.close() } }
        TrackLog.d(TAG, "QuickJsExecutor.unload($moduleId)")
    }

    fun unloadAll() {
        val all = synchronized(engineLock) {
            val values = pools.values.flatMap { it.made }
            pools.clear()
            values
        }
        all.forEach { runCatching { it.close() } }
        TrackLog.d(TAG, "QuickJsExecutor.unloadAll()")
    }

    // ── Code pre-processing ──────────────────────────────────────────────

    private fun preprocessModuleCode(jsCode: String): String {
        val code = jsCode.trim()

        val exportPattern = Regex("""^export\s+const\s+\w+\s*=\s*`""")
        val exportMatch = exportPattern.find(code)
        if (exportMatch != null) {
            val contentStart = exportMatch.range.last + 1
            var i = contentStart
            while (i < code.length) {
                if (code[i] == '\\' && i + 1 < code.length) { i += 2; continue }
                if (code[i] == '`') {
                    return code.substring(contentStart, i).trim()
                }
                i++
            }
            TrackLog.w(TAG, "  Template literal not closed, falling through to regex preprocess")
        }

        var result = code
        result = result.replace(Regex("""\bexport\s+default\s+(?=function|class|const|let|var|async)"""), "")
        result = result.replace(Regex("""\bexport\s+(const|let|var|function|class|async)\b"""), "$1")
        result = result.replace(Regex("""\bexport\s*\{[^}]*\}\s*;?"""), "")
        return result
    }

    // ── Console binding ──────────────────────────────────────────────────

    private fun bindConsole(qjs: QuickJs) {
        qjs.define("console") {
            function("log", object : FunctionBinding<Unit> {
                override fun invoke(args: Array<Any?>) {
                    TrackLog.d(TAG, "[JS] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
                }
            })
            function("error", object : FunctionBinding<Unit> {
                override fun invoke(args: Array<Any?>) {
                    TrackLog.e(TAG, "[JS-ERR] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
                }
            })
            function("warn", object : FunctionBinding<Unit> {
                override fun invoke(args: Array<Any?>) {
                    TrackLog.w(TAG, "[JS-WARN] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
                }
            })
            function("info", object : FunctionBinding<Unit> {
                override fun invoke(args: Array<Any?>) {
                    TrackLog.i(TAG, "[JS-INFO] ${args.joinToString(" ") { it?.toString() ?: "null" }}")
                }
            })
        }
    }

    // ── Fetch binding ────────────────────────────────────────────────────

    private suspend fun bindAsyncFetch(qjs: QuickJs, fetchBase: String) {
        qjs.define("__spine") {
            asyncFunction("fetch", object : AsyncFunctionBinding<String> {
                override suspend fun invoke(args: Array<Any?>): String {
                    val rawUrl = args[0]?.toString()
                        ?: throw IllegalArgumentException("fetch requires a URL")
                    val method = args[1]?.toString() ?: "GET"
                    val headersJson = args[2]?.toString() ?: "{}"
                    val body = args[3]?.toString()
                    val url = resolveUrl(rawUrl, fetchBase)

                    TrackLog.d(TAG, "  → fetch $method ${redactModuleUrl(url)}")
                    val (statusCode, responseBody) = fetchUrlSync(url, method, headersJson, body, fetchBase)
                    TrackLog.d(TAG, "    HTTP $statusCode (${responseBody.length} bytes)")

                    val respObj = JSONObject().apply {
                        put("status", statusCode)
                        put("ok", statusCode in 200..299)
                        put("body", responseBody)
                    }
                    return respObj.toString()
                }
            })
            asyncFunction("setTimeout", object : AsyncFunctionBinding<String> {
                override suspend fun invoke(args: Array<Any?>): String {
                    val ms = args.getOrNull(1)?.toString()?.toLongOrNull() ?: 0L
                    kotlinx.coroutines.delay(ms)
                    return "0"
                }
            })
            asyncFunction("clearTimeout", object : AsyncFunctionBinding<String> {
                override suspend fun invoke(args: Array<Any?>): String = "ok"
            })
        }

        qjs.evaluate<Unit>(
            """
            var fetch = async function(url, options) {
                var method = 'GET';
                var headers = '{}';
                var body = null;
                if (options) {
                    method = options.method || 'GET';
                    if (options.headers) {
                        if (typeof options.headers === 'string') {
                            headers = options.headers;
                        } else {
                            try { headers = JSON.stringify(options.headers); } catch(e) { headers = '{}'; }
                        }
                    }
                    if (options.body !== undefined && options.body !== null) {
                        body = typeof options.body === 'string' ? options.body : JSON.stringify(options.body);
                    }
                    if (options.signal && options.signal.aborted) {
                        throw new Error('Aborted');
                    }
                }
                var raw = JSON.parse(await __spine.fetch(url, method, headers, body));
                var respBody = raw.body;
                return {
                    ok: raw.ok,
                    status: raw.status,
                    statusText: raw.ok ? 'OK' : 'Error',
                    json: function() { try { return JSON.parse(respBody); } catch(e) { throw new Error('Invalid JSON: ' + respBody.substring(0, 200)); } },
                    text: function() { return respBody; },
                    arrayBuffer: function() { throw new Error('Not implemented'); },
                    clone: function() { return this; },
                    headers: { get: function(k) { return null; } }
                };
            };

            var setTimeout = async function(fn, ms) {
                await __spine.setTimeout(null, ms || 0);
                if (typeof fn === 'function') fn();
                return 0;
            };
            var clearTimeout = function(id) {};
            """.trimIndent()
        )
    }

    // ── URL resolution ───────────────────────────────────────────────────

    private fun resolveUrl(url: String, base: String): String {
        if (url.startsWith("http://") || url.startsWith("https://")) return url
        if (base.isEmpty()) return url
        return if (url.startsWith("/")) {
            val scheme = base.substringBefore("://")
            val host = base.substringAfter("://").substringBefore("/")
            "$scheme://$host$url"
        } else {
            "$base/$url"
        }
    }

    private fun fetchUrlSync(
        url: String,
        method: String,
        headersJson: String,
        body: String?,
        fetchBase: String,
    ): Pair<Int, String> {
        var currentUrl = url
        var currentHeaders = parseHeaders(headersJson)
        repeat(ModuleSandboxPolicy.MAX_REDIRECTS + 1) {
            if (!ModuleSandboxPolicy.allowsDestination(currentUrl, fetchBase)) {
                throw IllegalStateException("Module network destination is not permitted")
            }
            val builder = Request.Builder().url(currentUrl)
            var hasUserAgent = false
            for ((key, value) in currentHeaders) {
                builder.header(key, value)
                if (key.equals("user-agent", ignoreCase = true)) hasUserAgent = true
            }
            if (!hasUserAgent) builder.header("User-Agent", MODULE_USER_AGENT)

            when (method.uppercase(Locale.ROOT)) {
                "POST" -> builder.post((body ?: "").toRequestBody(JSON_MEDIA))
                "PUT" -> builder.put((body ?: "").toRequestBody(JSON_MEDIA))
                "DELETE" -> builder.delete()
                "HEAD" -> builder.head()
                else -> builder.get()
            }

            clientFor(fetchBase).newCall(builder.build()).execute().use { response ->
                if (response.code in 300..399) {
                    val next = response.header("Location")
                        ?.let { response.request.url.resolve(it)?.toString() }
                        ?: throw IllegalStateException("Module redirect without a usable Location")
                    currentHeaders = ModuleSandboxPolicy.headersForRedirect(currentUrl, next, currentHeaders)
                    currentUrl = next
                    return@repeat
                }
                val respBody = response.body ?: return response.code to ""
                if (respBody.contentLength() > ModuleSandboxPolicy.MAX_RESPONSE_BYTES) {
                    throw IllegalStateException("Module response exceeded the size limit")
                }
                val bytes = respBody.byteStream().use { readBounded(it, ModuleSandboxPolicy.MAX_RESPONSE_BYTES) }
                return response.code to bytes.toString(Charsets.UTF_8)
            }
        }
        throw IllegalStateException("Module request followed too many redirects")
    }

    private fun parseHeaders(headersJson: String): Map<String, String> = runCatching {
        val obj = JSONObject(headersJson)
        buildMap {
            for (key in obj.keys()) put(key, obj.optString(key, ""))
        }
    }.getOrDefault(emptyMap())

    private const val MODULE_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    // ── Polyfills ────────────────────────────────────────────────────────

    private const val POLYFILLS = """
        if (typeof AbortController === 'undefined') {
            var AbortController = function() { this.signal = { aborted: false }; };
            AbortController.prototype.abort = function() { this.signal.aborted = true; };
        }

        if (typeof Object.assign !== 'function') {
            Object.assign = function(target) {
                if (target == null) throw new TypeError('Cannot convert undefined or null to object');
                var to = Object(target);
                for (var i = 1; i < arguments.length; i++) {
                    var source = arguments[i];
                    if (source != null) {
                        for (var key in source) {
                            if (Object.prototype.hasOwnProperty.call(source, key)) {
                                to[key] = source[key];
                            }
                        }
                    }
                }
                return to;
            };
        }

        if (typeof Promise.any !== 'function') {
            Promise.any = function(promises) {
                return new Promise(function(resolve, reject) {
                    var errors = [];
                    var remaining = promises.length;
                    if (remaining === 0) { reject(new AggregateError([], 'All promises were rejected')); return; }
                    promises.forEach(function(p, i) {
                        Promise.resolve(p).then(resolve, function(e) {
                            errors[i] = e;
                            remaining--;
                            if (remaining === 0) reject(new AggregateError(errors, 'All promises were rejected'));
                        });
                    });
                });
            };
        }

        if (typeof Promise.allSettled !== 'function') {
            Promise.allSettled = function(promises) {
                return Promise.all(promises.map(function(p) {
                    return Promise.resolve(p).then(
                        function(value) { return { status: 'fulfilled', value: value }; },
                        function(reason) { return { status: 'rejected', reason: reason }; }
                    );
                }));
            };
        }

        if (typeof AggregateError === 'undefined') {
            var AggregateError = function(errors, message) {
                this.errors = errors;
                this.message = message || '';
                this.name = 'AggregateError';
            };
            AggregateError.prototype = Object.create(Error.prototype);
        }

        if (typeof atob === 'undefined') {
            var atob = function(input) {
                var chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/=';
                var str = String(input).replace(/=+${'$'}/, '');
                var output = '';
                for (var bc = 0, bs, buffer, idx = 0; buffer = str.charAt(idx++); ~buffer && (bs = bc % 4 ? bs * 64 + buffer : buffer, bc++ % 4) ? output += String.fromCharCode(255 & bs >> (-2 * bc & 6)) : 0) {
                    buffer = chars.indexOf(buffer);
                }
                return output;
            };
        }

        if (typeof setTimeout === 'undefined') {
            var __spine_timers = {};
            var __spine_timer_id = 0;
            var setTimeout = function(fn, ms) {
                var id = ++__spine_timer_id;
                __spine_timers[id] = { fn: fn, ms: ms || 0 };
                return id;
            };
            var clearTimeout = function(id) {
                if (__spine_timers[id]) delete __spine_timers[id];
            };
        }
        if (typeof clearTimeout === 'undefined') {
            var clearTimeout = function(id) {
                if (typeof __spine_timers !== 'undefined' && __spine_timers[id]) delete __spine_timers[id];
            };
        }

        if (typeof URL === 'undefined') {
            var URL = function(url, base) {
                this.href = url;
                try {
                    var a = url.replace(/^[^:]+:/, 'http:');
                    var match = a.match(/^\/\/([^/]+)(\/.*)?$/);
                    if (match) {
                        this.hostname = match[1];
                        this.pathname = match[2] || '/';
                    } else {
                        var m2 = a.match(/^https?:\/\/([^/]+)(\/.*)?$/);
                        if (m2) { this.hostname = m2[1]; this.pathname = m2[2] || '/'; }
                    }
                } catch(e) {}
            };
        }
    """
}
