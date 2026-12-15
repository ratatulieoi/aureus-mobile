package com.aureus.moneytracking.update

import android.net.Network
import android.util.JsonReader
import android.util.JsonToken
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.URI
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun parseRelease(text: String): UpdateRelease {
    require(text.length <= MAX_METADATA_BYTES)
    val fields = mutableMapOf<String, String>()
    JsonReader(StringReader(text)).use { reader ->
        reader.beginObject()
        while (reader.hasNext()) {
            val key = reader.nextName()
            require(key !in fields)
            val token = when (key) {
                "schemaVersion", "versionCode", "sizeBytes" -> JsonToken.NUMBER
                "packageName", "versionName", "tag", "sha256", "notes" -> JsonToken.STRING
                else -> throw IllegalArgumentException("Unexpected release field")
            }
            require(reader.peek() == token)
            fields[key] = reader.nextString()
        }
        reader.endObject()
        require(reader.peek() == JsonToken.END_DOCUMENT)
    }
    require(fields["schemaVersion"] == "1" && fields["packageName"] == PACKAGE_NAME)
    val release = UpdateRelease(
        versionName = fields.getValue("versionName"),
        versionCode = fields.getValue("versionCode").toInt(),
        sizeBytes = fields.getValue("sizeBytes").toLong(),
        notes = fields.getValue("notes"),
        sha256 = fields.getValue("sha256"),
    )
    require(fields["tag"] == release.tag)
    return release
}

internal object ReleaseSource {
    suspend fun metadata(network: Network): String = fetch(network, MANIFEST_URL, MAX_METADATA_BYTES.toLong()) { input ->
        val output = ByteArrayOutputStream()
        copyBounded(input, output, MAX_METADATA_BYTES.toLong())
        output.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }

    suspend fun download(network: Network, release: UpdateRelease, output: OutputStream, progress: suspend (Long) -> Unit) {
        fetch(network, release.apkUrl, release.sizeBytes) { input ->
            val bytes = copyBounded(input, output, release.sizeBytes, progress)
            if (bytes != release.sizeBytes) throw IOException("Incomplete download")
        }
    }

    private suspend fun <T> fetch(network: Network, url: String, limit: Long, read: suspend (InputStream) -> T): T {
        val original = URI(url)
        var current = original
        repeat(5) {
            currentCoroutineContext().ensureActive()
            // Keep every redirect on the network the user agreed to use.
            val connection = network.openConnection(current.toURL()) as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 15_000
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", "Aureus-Android")
                when (connection.responseCode) {
                    301, 302, 303, 307, 308 -> {
                        current = redirect(current, requireNotNull(connection.getHeaderField("Location")), original)
                    }
                    200 -> {
                        require(connection.contentLengthLong <= limit)
                        return connection.inputStream.use { read(it) }
                    }
                    else -> throw IOException("Release unavailable")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}

internal suspend fun copyBounded(
    input: InputStream,
    output: OutputStream,
    limit: Long,
    progress: suspend (Long) -> Unit = {},
): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) return total
        total += count
        require(total <= limit)
        output.write(buffer, 0, count)
        progress(total)
    }
}

internal suspend fun UpdateRelease.matches(input: InputStream): Boolean {
    val hash = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(64 * 1024)
    var bytes = 0L
    while (true) {
        currentCoroutineContext().ensureActive()
        val count = input.read(buffer)
        if (count < 0) return bytes == sizeBytes && hash.digest().toHexString() == sha256
        bytes += count
        if (bytes > sizeBytes) return false
        hash.update(buffer, 0, count)
    }
}
