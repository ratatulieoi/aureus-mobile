package com.aureus.moneytracking.migration

import android.app.ActivityManager
import android.content.Context
import android.net.http.SslError
import android.os.Process
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonToken
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import kotlin.coroutines.resume
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener

/** Raw strings only. The repository owns ledger validation, conversion, and commit. */
data class LegacyWebSnapshot(val values: Map<String, String>, val archiveFile: File) {
    override fun toString() = "LegacyWebSnapshot(redacted)"
}

private const val ORIGIN = "https://localhost"
private const val CAPTURE_URL = "$ORIGIN/_migration.html"
private const val CAPTURE_ASSET = "migration/legacy-webstorage.html"
private const val NONCE_TOKEN = "__AUREUS_CAPTURE_NONCE__"
private const val CHUNK_SIZE = 16_384
private const val RESPONSE_TIMEOUT_MS = 120_000L
private val captureMutex = Mutex()

/** Call from foreground initialization only, before any other WebView in the default process. */
suspend fun readLegacyWebStorage(context: Context): LegacyWebSnapshot = captureMutex.withLock {
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        requireDefaultProcess(app)
        val directory = File(app.noBackupFilesDir, "aureus")
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("Cannot create the migration directory.")
        val archive = AtomicFile(File(directory, "legacy-archive.json"))
        readOrCaptureLegacyArchive(archive, noLegacyProfile(app)) { capturePayload(app) }
    }
}

internal suspend fun readOrCaptureLegacyArchive(
    archive: AtomicFile,
    noProfile: Boolean,
    capture: suspend () -> String,
): LegacyWebSnapshot {
    val existing = readArchiveIfPresent(archive)
    val payload = if (noProfile && existing?.values.isNullOrEmpty()) {
        // A new installation must also work offline on a device without a WebView provider.
        """{"version":1,"origin":"$ORIGIN","capturedAtEpochMillis":${System.currentTimeMillis()},"values":[]}"""
    } else {
        capture()
    }
    val values = decodePayload(payload)
    verifyLegacySource(values, existing?.values)
    if (values.keys.none { it.startsWith("aureusLedgerV") || it == "transactions" || it == "subscriptions" }) {
        val files = archive.baseFile.parentFile!!.list() ?: throw IOException("Cannot inspect the migration directory.")
        if (files.any { it.startsWith("ledger.json") || it.startsWith("ledger-established") || it.startsWith("recovery-") }) {
            throw IOException("Native ledger files exist. Cannot initialize an empty ledger.")
        }
    }
    return existing ?: archivePayload(archive, payload, values)
}

/** Probe the current default profile for the schema 1 upgrade check. Never opens the archive. */
suspend fun readCurrentLegacyValues(context: Context): Map<String, String> = captureMutex.withLock {
    withContext(Dispatchers.IO) {
        val app = context.applicationContext
        requireDefaultProcess(app)
        decodePayload(capturePayload(app))
    }
}

private fun requireDefaultProcess(context: Context) {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val name = manager.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName
    if (name != context.applicationInfo.processName || name != context.packageName) {
        throw IOException("Legacy storage requires the default application process.")
    }
}

private fun noLegacyProfile(app: Context): Boolean {
    // Android can update an unopened app. Capacitor preferences warrant a probe, not proof of a ledger.
    val entries = app.dataDir.list() ?: throw IOException("Cannot check for an existing WebView profile.")
    if (entries.any { it.startsWith("app_webview_") }) throw IOException("Unexpected WebView profile.")
    return entries.none { it.startsWith("app_webview") } &&
        app.getSharedPreferences("CapWebViewSettings", Context.MODE_PRIVATE).all.isEmpty()
}

internal fun verifyLegacySource(current: Map<String, String>, archived: Map<String, String>?) {
    if (archived != null && archived != current) {
        throw IOException("The current WebView data differs from the saved migration archive. Both sources were kept.")
    }
}

private suspend fun capturePayload(app: Context): String {
    val nonce = ByteArray(24).also { SecureRandom().nextBytes(it) }.hex()
    val template = app.assets.open(CAPTURE_ASSET).bufferedReader().use { it.readText() }
    if (template.split(NONCE_TOKEN).size != 2) throw IOException("Invalid migration document.")
    val document = template.replace(NONCE_TOKEN, nonce).toByteArray()
    return withContext(Dispatchers.Main.immediate) { captureOnMain(app, document, nonce) }
}

private suspend fun captureOnMain(context: Context, document: ByteArray, nonce: String): String = coroutineScope {
    val loaded = CompletableDeferred<Unit>()
    val failed = CompletableDeferred<Nothing>()
    var webView: WebView? = null

    fun fail(message: String) {
        failed.completeExceptionally(IOException(message))
    }

    try {
        val view = try {
            // Recent WebView versions enable inspection automatically in debuggable APKs.
            WebView.setWebContentsDebuggingEnabled(false)
            WebView(context)
        } catch (error: RuntimeException) {
            throw IOException("Android WebView is unavailable. Enable or update it and retry.", error)
        }
        webView = view
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            setAllowFileAccessFromFileURLs(false)
            @Suppress("DEPRECATION")
            setAllowUniversalAccessFromFileURLs(false)
            blockNetworkLoads = true
            blockNetworkImage = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                if (request.url.toString() == CAPTURE_URL && request.isForMainFrame && request.method == "GET") {
                    return WebResourceResponse(
                        "text/html", "UTF-8", 200, "OK",
                        mapOf(
                            "Content-Security-Policy" to "default-src 'none'; script-src 'nonce-$nonce'; " +
                                "connect-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
                            "Cache-Control" to "no-store",
                            "X-Content-Type-Options" to "nosniff",
                            "Referrer-Policy" to "no-referrer",
                        ),
                        ByteArrayInputStream(document),
                    )
                }
                fail("Legacy capture blocked an unexpected resource request.")
                return WebResourceResponse(
                    "text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)),
                )
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                fail("Legacy capture blocked an unexpected navigation.")
                return true
            }

            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                if (url != CAPTURE_URL) {
                    view.stopLoading()
                    fail("Legacy capture left its trusted document.")
                }
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (url == CAPTURE_URL && view.url == CAPTURE_URL) loaded.complete(Unit)
                else fail("Legacy capture did not finish at the expected origin.")
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                fail("Legacy capture WebView load failed.")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                fail("Legacy capture WebView received an HTTP error.")
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                fail("Legacy capture unexpectedly attempted a TLS connection.")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                webView = null
                view.destroy()
                fail("Legacy capture renderer exited.")
                return true
            }
        }
        view.loadUrl(CAPTURE_URL)
        val transfer = async {
            withTimeoutOrNull(RESPONSE_TIMEOUT_MS) { loaded.await() }
                ?: throw IOException("Legacy capture document did not load within two minutes.")
            try {
                transferSnapshot(view, nonce)
            } catch (_: JSONException) {
                throw IOException("Legacy WebView returned a malformed capture response.")
            }
        }
        try {
            select {
                failed.onAwait { it }
                transfer.onAwait { it }
            }
        } finally {
            transfer.cancel()
        }
    } finally {
        // This non-suspending cleanup also runs on the owning thread after cancellation.
        webView?.let { view ->
            try {
                view.stopLoading()
            } finally {
                view.destroy()
            }
        }
    }
}

private suspend fun transferSnapshot(view: WebView, nonce: String): String {
    val header = evaluateReply(view, "header()")
    val length = header.get("length") as? Int ?: throw IOException("Invalid legacy payload length.")
    val chunks = header.get("chunks") as? Int ?: throw IOException("Invalid legacy chunk count.")
    val checksum = header.get("crc32") as? String ?: throw IOException("Invalid legacy checksum.")
    if (header.get("version") != 1 || header.get("nonce") != nonce || header.get("chunkSize") != CHUNK_SIZE ||
        length <= 0 || chunks != (length - 1) / CHUNK_SIZE + 1 || !checksum.matches(Regex("[0-9a-f]{8}"))
    ) throw IOException("Legacy capture protocol or document identity mismatch.")

    val output = StringBuilder()
    val crc = CRC32()
    repeat(chunks) { index ->
        val reply = evaluateReply(view, "chunk($index)")
        val data = reply.get("data") as? String ?: throw IOException("Missing legacy capture data.")
        val expected = minOf(CHUNK_SIZE, length - index * CHUNK_SIZE)
        if (reply.get("index") != index || data.length != expected || data.any { it.code > 127 }) {
            throw IOException("Legacy capture chunk is missing, out of order, or invalid.")
        }
        output.append(data)
        crc.update(data.toByteArray(Charsets.US_ASCII))
        yield()
    }
    val finish = evaluateReply(view, "finish()")
    if (output.length != length || crc.value.toString(16).padStart(8, '0') != checksum ||
        finish.get("complete") != true || finish.get("nonce") != nonce ||
        finish.get("length") != length || finish.get("crc32") != checksum
    ) throw IOException("Legacy storage changed or the transfer failed its integrity check.")
    return output.toString()
}

private suspend fun evaluateReply(view: WebView, operation: String): JSONObject {
    currentCoroutineContext().ensureActive()
    val result = withTimeoutOrNull(RESPONSE_TIMEOUT_MS) {
        suspendCancellableCoroutine<String> { continuation ->
            view.evaluateJavascript("window.__aureusLegacySnapshot.$operation") { value ->
                if (continuation.isActive) continuation.resume(value ?: "null")
            }
        }
    } ?: throw IOException("Legacy capture script did not respond within two minutes.")
    // The outer JSON string can use six characters per ASCII code unit.
    if (result.length > CHUNK_SIZE * 6 + 4096) throw IOException("Oversized legacy protocol response.")
    val inner = JSONTokener(result).nextValue() as? String ?: throw IOException("Missing legacy capture response.")
    val reply = JSONObject(inner)
    if (reply.has("error")) throw IOException("Cannot read a stable legacy WebView snapshot.")
    return reply
}

private fun JsonReader.rawString(): String {
    require(peek() == JsonToken.STRING)
    return nextString()
}

private fun readObject(text: String, fields: Set<String>, read: JsonReader.(String) -> Unit) {
    try {
        JsonReader(text.reader()).use { reader ->
            val remaining = fields.toMutableSet()
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                require(remaining.remove(key))
                reader.read(key)
            }
            reader.endObject()
            require(remaining.isEmpty() && reader.peek() == JsonToken.END_DOCUMENT)
        }
    } catch (_: Exception) {
        // Parser diagnostics can contain financial strings. Do not expose them to the caller.
        throw IOException("Invalid legacy archive structure or content.")
    }
}

private fun decodePayload(payload: String): Map<String, String> {
    if (payload.any { it.code > 127 }) throw IOException("Legacy payload is not ASCII JSON.")
    val values = linkedMapOf<String, String>()
    readObject(payload, setOf("version", "origin", "capturedAtEpochMillis", "values")) { key ->
        when (key) {
            "version" -> require(peek() == JsonToken.NUMBER && nextString() == "1")
            "origin" -> require(rawString() == ORIGIN)
            "capturedAtEpochMillis" -> require(peek() == JsonToken.NUMBER && nextString().toLong() > 0)
            "values" -> {
                beginArray()
                while (hasNext()) {
                    beginArray()
                    require(values.put(rawString(), rawString()) == null)
                    endArray()
                }
                endArray()
            }
        }
    }
    return values
}

private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
private fun sha256(payload: String) = MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.US_ASCII)).hex()

private fun decodeArchive(bytes: ByteArray, file: File): LegacyWebSnapshot {
    if (bytes.any { it < 0 }) throw IOException("Legacy archive is not ASCII JSON.")
    var payload = ""
    var digest = ""
    readObject(bytes.toString(Charsets.US_ASCII), setOf("archiveVersion", "payloadSha256", "payload")) { key ->
        when (key) {
            "archiveVersion" -> require(peek() == JsonToken.NUMBER && nextString() == "1")
            "payloadSha256" -> digest = rawString()
            "payload" -> payload = rawString()
        }
    }
    if (sha256(payload) != digest) throw IOException("Legacy archive SHA-256 integrity check failed.")
    return LegacyWebSnapshot(decodePayload(payload), file)
}

private fun readArchiveIfPresent(archive: AtomicFile): LegacyWebSnapshot? {
    val file = archive.baseFile
    val directory = file.parentFile!!
    val entries = directory.list() ?: throw IOException("Cannot inspect the private migration directory.")
    // openRead can discard a base file or unfinished write when it sees competing AtomicFile generations.
    if ("${file.name}.new" in entries || (file.name in entries && "${file.name}.bak" in entries)) {
        throw IOException("Legacy archive has an incomplete or ambiguous write. No files were replaced.")
    }
    val input = try {
        archive.openRead()
    } catch (error: FileNotFoundException) {
        if (file.name in entries || "${file.name}.bak" in entries) throw IOException("Legacy archive is unreadable.", error)
        return null
    }
    return input.use { stream ->
        val snapshot = decodeArchive(stream.readBytes(), file)
        Os.fsync(stream.fd)
        syncDirectory(directory)
        syncDirectory(directory.parentFile!!)
        snapshot
    }
}

private suspend fun archivePayload(archive: AtomicFile, payload: String, values: Map<String, String>): LegacyWebSnapshot {
    val bytes = JSONObject()
        .put("archiveVersion", 1)
        .put("payloadSha256", sha256(payload))
        .put("payload", payload)
        .toString().toByteArray(Charsets.US_ASCII)
    if (readArchiveIfPresent(archive) != null) throw IOException("Another migration archive appeared during capture.")
    currentCoroutineContext().ensureActive()
    val stream = archive.startWrite()
    try {
        stream.write(bytes)
        stream.fd.sync()
        archive.finishWrite(stream)
    } catch (error: Exception) {
        archive.failWrite(stream)
        throw IOException("Cannot save the legacy archive. WebView storage was not changed.", error)
    }
    val directory = archive.baseFile.parentFile!!
    syncDirectory(directory)
    syncDirectory(directory.parentFile!!)
    val reread = archive.openRead().use { it.readBytes() }
    if (!bytes.contentEquals(reread)) throw IOException("Legacy archive reread differs from the captured bytes.")
    val snapshot = decodeArchive(reread, archive.baseFile)
    if (snapshot.values != values) throw IOException("Legacy archive does not match WebView storage.")
    return snapshot
}

private fun syncDirectory(directory: File) {
    val descriptor = Os.open(directory.absolutePath, OsConstants.O_RDONLY, 0)
    try {
        if (!OsConstants.S_ISDIR(Os.fstat(descriptor).st_mode)) throw IOException("Sync target is not a directory.")
        Os.fsync(descriptor)
    } finally {
        Os.close(descriptor)
    }
}
