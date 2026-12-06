package com.aureus.moneytracking.migration

import android.app.ActivityManager
import android.content.Context
import android.net.http.SslError
import android.os.Process
import android.system.Os
import android.system.OsConstants
import android.util.AtomicFile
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
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.CRC32
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume

/** Raw strings only. Ledger validation, commit, and the migration marker belong to the repository. */
data class LegacyWebSnapshot(val values: Map<String, String>, val archiveFile: File)

private const val CAPTURE_URL = "https://localhost/_migration.html"
private const val CAPTURE_ASSET = "migration/legacy-webstorage.html"
private const val NONCE_TOKEN = "__AUREUS_CAPTURE_NONCE__"
private const val CHUNK_SIZE = 16_384
// A hung renderer must not stall startup forever. This is a response timeout, not a backup-size cap.
private const val RESPONSE_TIMEOUT_MS = 120_000L
private val captureMutex = Mutex()

/**
 * Run before creating any other WebView, in the default app process with no data-directory suffix.
 * Uses the existing default profile. Never launches the old app or writes to its WebStorage.
 * Reuses the verified archive before creating a WebView. Invalid archives fail without recapture.
 * The immutable archive is noBackupFilesDir/aureus/legacy-archive.json.
 * Its envelope and exact-payload SHA-256 format are documented in .pi/plans/native-migration-api.md.
 */
suspend fun readLegacyWebStorage(context: Context): LegacyWebSnapshot = captureMutex.withLock {
    val app = context.applicationContext
    val archive = withContext(Dispatchers.IO) {
        val directory = File(app.noBackupFilesDir, "aureus")
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("Cannot create the private legacy archive directory.")
        }
        AtomicFile(File(directory, "legacy-archive.json"))
    }
    val existing = withContext(Dispatchers.IO) { readArchiveIfPresent(archive) }
    if (existing != null) return@withLock existing
    requireDefaultProcess(app)
    val nonce = ByteArray(24).also { SecureRandom().nextBytes(it) }
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    val document = withContext(Dispatchers.IO) {
        val template = app.assets.open(CAPTURE_ASSET).bufferedReader(Charsets.UTF_8).use { it.readText() }
        if (template.split(NONCE_TOKEN).size != 2) {
            throw IOException("Trusted legacy capture asset has an invalid nonce placeholder.")
        }
        template.replace(NONCE_TOKEN, nonce).toByteArray(Charsets.UTF_8)
    }
    val payload = withContext(Dispatchers.Main.immediate) {
        captureOnMain(app, document, nonce)
    }
    withContext(Dispatchers.IO) {
        decodePayload(payload)
        currentCoroutineContext().ensureActive()
        archivePayload(archive, payload)
    }
}

private fun requireDefaultProcess(context: Context) {
    val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val name = manager.runningAppProcesses?.firstOrNull { it.pid == Process.myPid() }?.processName
    if (name != context.applicationInfo.processName || name != context.packageName) {
        throw IOException("Legacy storage must be read in the default application process, before any other WebView.")
    }
}

private suspend fun captureOnMain(context: Context, document: ByteArray, nonce: String): String = coroutineScope {
    val loaded = CompletableDeferred<Unit>()
    val failed = CompletableDeferred<Nothing>()
    var webView: WebView? = null

    fun fail(message: String) {
        failed.completeExceptionally(IOException(message))
    }

    try {
        val view = WebView(context)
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
                // Interception runs off the UI thread. Report failure there, but never touch the view.
                fail("Legacy capture blocked an unexpected resource request.")
                return WebResourceResponse(
                    "text/plain", "UTF-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)),
                )
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                fail("Legacy capture blocked an unexpected navigation.")
                return true
            }

            @Suppress("DEPRECATION")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean {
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
                if (url == CAPTURE_URL && view.url == CAPTURE_URL) {
                    loaded.complete(Unit)
                } else {
                    fail("Legacy capture did not finish at the expected origin.")
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                fail("Legacy capture WebView load failed with code ${error.errorCode}.")
            }

            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
                fail("Legacy capture WebView received HTTP ${response.statusCode}.")
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                fail("Legacy capture unexpectedly attempted a TLS connection.")
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                webView = null
                view.destroy()
                fail("Legacy capture renderer exited. Existing storage and archives were not changed.")
                return true
            }
        }
        // No data-directory suffix, custom profile, bridge, loadData, or old frontend runtime.
        view.loadUrl(CAPTURE_URL)
        val transfer = async {
            withTimeoutOrNull(RESPONSE_TIMEOUT_MS) { loaded.await() }
                ?: throw IOException("Legacy capture document did not load within two minutes.")
            val header = evaluateReply(view, "header()")
            if (header.getInt("version") != 1 || header.getString("nonce") != nonce ||
                header.getInt("chunkSize") != CHUNK_SIZE
            ) {
                throw IOException("Legacy capture protocol or document identity mismatch.")
            }
            val length = header.getLong("length")
            val chunks = header.getLong("chunks")
            val checksum = header.getString("crc32")
            // StringBuilder/JVM strings use Int indexing. Reject overflow rather than truncate a capture.
            if (length <= 0 || length > Int.MAX_VALUE ||
                chunks != (length + CHUNK_SIZE - 1) / CHUNK_SIZE ||
                !checksum.matches(Regex("[0-9a-f]{8}"))
            ) {
                throw IOException("Legacy snapshot metadata exceeds JVM string capacity or is invalid.")
            }
            val output = StringBuilder()
            val crc = CRC32()
            for (index in 0 until chunks.toInt()) {
                currentCoroutineContext().ensureActive()
                val reply = evaluateReply(view, "chunk($index)")
                val data = reply.getString("data")
                val expected = minOf(CHUNK_SIZE.toLong(), length - index.toLong() * CHUNK_SIZE).toInt()
                if (reply.getInt("index") != index || data.length != expected || data.any { it.code > 127 }) {
                    throw IOException("Legacy capture chunk $index is missing, out of order, or invalid.")
                }
                output.append(data)
                crc.update(data.toByteArray(Charsets.US_ASCII))
                yield()
            }
            val actualChecksum = java.lang.Long.toHexString(crc.value).padStart(8, '0')
            if (output.length.toLong() != length || actualChecksum != checksum) {
                throw IOException("Legacy snapshot length or CRC32 integrity check failed.")
            }
            val finish = evaluateReply(view, "finish()")
            if (!finish.getBoolean("complete") || finish.getString("nonce") != nonce ||
                finish.getLong("length") != length || finish.getString("crc32") != checksum
            ) {
                throw IOException("Legacy storage changed or capture did not complete.")
            }
            output.toString()
        }
        try {
            select {
                failed.onAwait { it }
                transfer.onAwait { it }
            }
        } finally {
            transfer.cancel()
        }
    } catch (error: JSONException) {
        throw IOException("Legacy WebView returned a malformed capture response.", error)
    } finally {
        // Cancellation must still destroy the view on its owning thread. Never clear storage or cache.
        withContext(NonCancellable + Dispatchers.Main.immediate) {
            val view = webView
            webView = null
            if (view != null) {
                try {
                    view.stopLoading()
                } finally {
                    view.destroy()
                }
            }
        }
    }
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
    // A 16 KiB ASCII chunk needs at most six chars per unit if the outer JSON escapes HTML characters.
    if (result.length > CHUNK_SIZE * 6 + 4096) {
        throw IOException("Legacy WebView returned an oversized protocol response.")
    }
    val inner = JSONTokener(result).nextValue() as? String
        ?: throw IOException("Trusted legacy capture script did not return a response.")
    val reply = JSONObject(inner)
    if (reply.has("error")) {
        throw IOException("Legacy localStorage capture failed: ${reply.getString("error")}")
    }
    return reply
}

private fun decodePayload(payload: String): Map<String, String> {
    try {
        if (payload.any { it.code > 127 }) {
            throw IOException("Legacy archive payload is not lossless ASCII JSON.")
        }
        val tokener = JSONTokener(payload)
        val root = tokener.nextValue() as? JSONObject
            ?: throw IOException("Legacy archive payload is not a JSON object.")
        if (tokener.nextClean() != '\u0000' || root.length() != 4 || root.get("version") != 1 ||
            root.get("origin") != "https://localhost"
        ) {
            throw IOException("Legacy archive version or origin mismatch, or trailing content.")
        }
        val capturedAt = root.get("capturedAtEpochMillis")
        if ((capturedAt !is Long && capturedAt !is Int) || (capturedAt as Number).toLong() <= 0) {
            throw IOException("Legacy archive capture timestamp is invalid.")
        }
        val entries = root.getJSONArray("values")
        val values = LinkedHashMap<String, String>()
        for (index in 0 until entries.length()) {
            val entry = entries.get(index) as? JSONArray
                ?: throw IOException("Legacy archive entry $index is not a key/value pair.")
            if (entry.length() != 2 || entry.get(0) !is String || entry.get(1) !is String) {
                throw IOException("Legacy archive entry $index does not contain two raw strings.")
            }
            val key = entry.getString(0)
            if (values.put(key, entry.getString(1)) != null) {
                throw IOException("Legacy archive contains a duplicate key; capture was not complete.")
            }
        }
        return values.toMap()
    } catch (error: JSONException) {
        throw IOException("Legacy snapshot is not valid archive JSON.", error)
    }
}

private fun readArchiveIfPresent(archive: AtomicFile): LegacyWebSnapshot? {
    val input = try {
        // openRead restores AtomicFile's legacy .bak before deciding whether the base file exists.
        archive.openRead()
    } catch (error: FileNotFoundException) {
        val file = archive.baseFile
        val names = file.parentFile!!.list()
            ?: throw IOException("Cannot inspect the private legacy archive directory.", error)
        if (names.any { it == file.name || it == "${file.name}.bak" || it == "${file.name}.new" }) {
            throw IOException("Legacy archive is unreadable or has an incomplete AtomicFile write. Capture was not retried.", error)
        }
        return null
    }
    return input.use { stream ->
        val snapshot = decodeArchive(stream.readBytes(), archive.baseFile)
        // API 24 can leave a complete first-write base file before its data was synced.
        Os.fsync(stream.fd)
        val directory = archive.baseFile.parentFile!!
        syncDirectory(directory)
        syncDirectory(directory.parentFile!!)
        snapshot
    }
}

private fun decodeArchive(bytes: ByteArray, file: File): LegacyWebSnapshot {
    try {
        if (bytes.any { (it.toInt() and 255) > 127 }) {
            throw IOException("Legacy archive envelope is not ASCII JSON.")
        }
        val tokener = JSONTokener(bytes.toString(Charsets.US_ASCII))
        val envelope = tokener.nextValue() as? JSONObject
            ?: throw IOException("Legacy archive envelope is not a JSON object.")
        if (tokener.nextClean() != '\u0000' || envelope.get("archiveVersion") != 1 || envelope.length() != 3) {
            throw IOException("Legacy archive envelope version or structure is invalid.")
        }
        val payload = envelope.get("payload") as? String
            ?: throw IOException("Legacy archive payload is not a raw JSON string.")
        val digest = envelope.get("payloadSha256") as? String
            ?: throw IOException("Legacy archive has no SHA-256 digest.")
        if (payload.any { it.code > 127 } || !digest.matches(Regex("[0-9a-f]{64}")) ||
            sha256(payload.toByteArray(Charsets.US_ASCII)) != digest
        ) {
            throw IOException("Legacy archive SHA-256 integrity check failed. Capture was not retried.")
        }
        return LegacyWebSnapshot(decodePayload(payload), file)
    } catch (error: JSONException) {
        throw IOException("Legacy archive is malformed. Capture was not retried.", error)
    }
}

private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02x".format(it.toInt() and 255) }

private fun archivePayload(archive: AtomicFile, payload: String): LegacyWebSnapshot {
    // Only this reader writes the archive. The process-wide capture mutex also covers this recheck.
    readArchiveIfPresent(archive)?.let { return it }
    val bytes = JSONObject()
        .put("archiveVersion", 1)
        .put("payloadSha256", sha256(payload.toByteArray(Charsets.US_ASCII)))
        .put("payload", payload)
        .toString().toByteArray(Charsets.US_ASCII)
    var output: FileOutputStream? = null
    try {
        val stream = archive.startWrite()
        output = stream
        stream.write(bytes)
        // Propagate sync failures instead of relying on AtomicFile's internally logged sync errors.
        stream.fd.sync()
        archive.finishWrite(stream)
        output = null
        val directory = archive.baseFile.parentFile!!
        syncDirectory(directory)
        syncDirectory(directory.parentFile!!)
        val reread = archive.openRead().use { it.readBytes() }
        if (!bytes.contentEquals(reread)) {
            throw IOException("Legacy archive reread differs from the captured bytes.")
        }
        return decodeArchive(reread, archive.baseFile)
    } catch (error: Exception) {
        if (output != null) archive.failWrite(output)
        // A committed archive remains available even when its reread or directory sync fails.
        throw IOException("Could not durably archive and verify legacy storage. Existing WebStorage was not changed.", error)
    }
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
