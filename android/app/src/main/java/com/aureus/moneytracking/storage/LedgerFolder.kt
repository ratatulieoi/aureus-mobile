package com.aureus.moneytracking.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.storage.StorageManager
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.platform.decodeBackupText
import com.aureus.moneytracking.platform.readBackupBytes
import java.io.IOException
import java.util.UUID

internal const val DATA = "Data.aureus"
internal const val REPORT = "Transaksi.csv"
internal const val FOLDER_CHANGED = "Isi folder berubah. Periksa berkas atau ganti folder."
internal class FolderProblem(message: String) : IOException(message)
internal data class FolderBook(val preview: BackupPreview, val revision: String, val name: String, val base: String? = null)

/** SAF has no atomic replace. Stage and reread before moving the last verified file aside. */
internal class LedgerFolder(private val resolver: ContentResolver, val tree: Uri) {
    private val root = Documents.buildDocumentUriUsingTree(tree, Documents.getTreeDocumentId(tree))
    private val pending = Regex("Data-(new|[a-f0-9]{64})-([a-f0-9]{64})\\.aureus")
    private val previous = Regex("Data-([a-f0-9]{64})\\.previous\\.aureus")
    private val csvStage = Regex("Transaksi-(?:(?:new|[a-f0-9]{64})-[a-f0-9]{64}|[a-f0-9]{64}\\.previous)\\.csv")

    private fun name(uri: Uri): String = resolver.query(uri, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)?.use {
        if (!it.moveToFirst()) throw IOException()
        it.getString(0) ?: throw IOException()
    } ?: throw IOException()

    private fun children(parent: Uri): Map<String, Uri> {
        val list = Documents.buildChildDocumentsUriUsingTree(tree, Documents.getDocumentId(parent))
        val fields = arrayOf(Document.COLUMN_DISPLAY_NAME, Document.COLUMN_DOCUMENT_ID)
        return resolver.query(list, fields, null, null, null)?.use { cursor ->
            val files = mutableMapOf<String, Uri>()
            if (cursor.extras.getBoolean(Documents.EXTRA_LOADING) || cursor.extras.containsKey(Documents.EXTRA_ERROR)) throw IOException()
            while (cursor.moveToNext()) {
                val label = cursor.getString(0) ?: throw IOException()
                val uri = Documents.buildDocumentUriUsingTree(tree, cursor.getString(1) ?: throw IOException())
                if (files.put(label, uri) != null) throw FolderProblem("Ada nama berkas yang sama. Pilih folder lain.")
            }
            files
        } ?: throw IOException()
    }

    fun directory(createIfMissing: Boolean = true): Uri {
        val selected = name(root)
        if (selected == "Aureus") return root
        val entries = children(root)
        if (DATA in entries || entries.keys.any { pending.matches(it) || previous.matches(it) }) return root
        // Older versions created aureus/Aureus. Keep using that directory if it already exists.
        entries["Aureus"]?.let { return it }
        if (selected.equals("Aureus", ignoreCase = true)) return root
        if (!createIfMissing) throw FolderProblem("Pilih folder yang berisi data Aureus.")
        return create(root, Document.MIME_TYPE_DIR, "Aureus")
    }

    // Only Android's external storage provider encodes a volume and path in its document IDs.
    fun displayPath(context: Context, dir: Uri): String {
        if (dir.authority == "com.android.externalstorage.documents") {
            val id = Documents.getDocumentId(dir)
            val volume = id.substringBefore(':')
            val storage = if (volume == "primary") "Penyimpanan internal" else {
                context.getSystemService(StorageManager::class.java)?.storageVolumes
                    ?.firstOrNull { volume.equals(it.uuid, ignoreCase = true) }?.getDescription(context)
                    ?: "Penyimpanan eksternal"
            }
            return (listOf(storage) + id.substringAfter(':', "").split('/').filter { it.isNotEmpty() }).joinToString(" / ")
        }
        val provider = dir.authority?.let { context.packageManager.resolveContentProvider(it, 0) }
        val app = provider?.applicationInfo?.loadLabel(context.packageManager)?.toString()
        return listOfNotNull(app, name(root), if (root == dir) null else name(dir)).joinToString(" / ")
    }

    private fun conflict(): Nothing = throw FolderProblem(FOLDER_CHANGED)

    private fun create(parent: Uri, mime: String, label: String): Uri {
        val uri = Documents.createDocument(resolver, parent, mime, label) ?: throw IOException()
        if (name(uri) != label || children(parent)[label] != uri) throw IOException()
        return uri
    }

    private fun read(uri: Uri): ByteArray = resolver.openInputStream(uri)?.use(::readBackupBytes) ?: throw IOException()

    private fun book(label: String, uri: Uri): FolderBook {
        val bytes = read(uri)
        return FolderBook(BackupCodec.decode(decodeBackupText(bytes)), bytes.sha256(), label)
    }

    private fun stages(files: Map<String, Uri>) = files.keys.filter { label ->
        val target = pending.matchEntire(label)?.groupValues?.get(2)
        target != null && read(files.getValue(label)).sha256() == target
    }

    fun current(dir: Uri): FolderBook? {
        val files = children(dir)
        if (stages(files).isNotEmpty()) conflict()
        return files[DATA]?.let { book(DATA, it) }
    }

    fun isDataFile(dir: Uri, document: Uri): Boolean {
        if (document.authority != tree.authority) return false
        val data = children(dir)[DATA] ?: return false
        return Documents.getDocumentId(data) == Documents.getDocumentId(document)
    }

    fun open(dir: Uri): FolderBook? {
        val files = children(dir)
        val current = files[DATA]?.let { book(DATA, it) }
        val stages = stages(files)
        val backups = files.keys.filter { previous.matches(it) }
        if (stages.size > 1 || backups.size > 1) conflict()
        val old = backups.singleOrNull()?.let { label ->
            book(label, files.getValue(label)).also { if (it.revision != previous.matchEntire(label)!!.groupValues[1]) conflict() }
        }
        val base = current ?: old
        val label = stages.singleOrNull() ?: return base
        val (_, parent, target) = pending.matchEntire(label)!!.groupValues
        if (parent != (base?.revision ?: "new")) conflict()
        return book(label, files.getValue(label)).also { if (it.revision != target) conflict() }.copy(base = base?.revision)
    }

    fun recover(dir: Uri, book: FolderBook) {
        when {
            pending.matches(book.name) -> publish(dir, DATA, book.base, book.revision, null)
            previous.matches(book.name) -> move(dir, book.name, DATA, book.revision)
            else -> verify(dir, DATA, book.revision)
        }
    }

    fun report(dir: Uri, digest: String): ByteArray {
        val uri = children(dir)[REPORT] ?: throw FolderProblem("Transaksi.csv tidak ditemukan. Pilih Coba lagi untuk membuatnya kembali.")
        val bytes = read(uri)
        if (uri == dir || uri == root || bytes.sha256() != digest || children(dir)[REPORT] != uri) {
            throw FolderProblem("Transaksi.csv berubah. Pindahkan berkas yang berbeda, lalu pilih Coba lagi.")
        }
        return bytes
    }

    fun ensureNew(dir: Uri) {
        val names = children(dir).keys
        if (names.any {
                it.equals(DATA, true) || it.equals(REPORT, true) || pending.matches(it) || previous.matches(it) || csvStage.matches(it)
            }) {
            throw FolderProblem("Sudah ada berkas Aureus. Pilih folder kosong.")
        }
    }

    /** Stage both files before publishing either. Partial writes use unique, non-reserved names. */
    fun publishNew(dir: Uri, data: ByteArray, revision: String, report: ByteArray, csv: String, checkReady: () -> Unit) {
        val prefix = "Salinan-${UUID.randomUUID()}"
        val created = mutableMapOf<String, Pair<Uri, String>>()
        fun prepare(label: String, bytes: ByteArray, digest: String) {
            val staged = "$prefix.${label.substringAfter('.')}"
            if (staged in children(dir)) conflict()
            created[staged] = stage(dir, staged, bytes) to digest
        }
        fun finish(label: String) {
            val staged = "$prefix.${label.substringAfter('.')}"
            val (uri, digest) = created.getValue(staged)
            val moved = move(dir, staged, label, digest, uri)
            created.remove(staged)
            created[label] = moved to digest
        }
        try {
            prepare(DATA, data, revision)
            prepare(REPORT, report, csv)
            ensureNew(dir)
            checkReady()
            finish(DATA)
            finish(REPORT)
            verify(dir, DATA, revision)
            verify(dir, REPORT, csv)
            checkReady()
        } catch (failure: Throwable) {
            // A provider may have changed the file or its identity. Leave uncertain copies alone.
            for ((label, entry) in created) {
                val (uri, digest) = entry
                try {
                    if (children(dir)[label] == uri && read(uri).sha256() == digest) Documents.deleteDocument(resolver, uri)
                } catch (_: Exception) { /* Best effort only. */ }
            }
            throw failure
        }
    }

    private fun move(dir: Uri, from: String, to: String, digest: String, expected: Uri? = null): Uri {
        val files = children(dir)
        val source = files[from] ?: conflict()
        if ((expected != null && source != expected) || to in files || read(source).sha256() != digest) conflict()
        val moved = Documents.renameDocument(resolver, source, to) ?: throw IOException()
        if (children(dir)[to] != moved || read(moved).sha256() != digest) conflict()
        return moved
    }

    private fun delete(dir: Uri, label: String, digest: String) {
        val uri = children(dir)[label] ?: return
        if (read(uri).sha256() != digest) conflict()
        if (!Documents.deleteDocument(resolver, uri)) throw IOException()
    }

    private fun stage(dir: Uri, label: String, bytes: ByteArray): Uri {
        val uri = create(dir, if (label.endsWith(".csv")) "text/csv" else "application/octet-stream", label)
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException()
        if (!read(uri).contentEquals(bytes)) throw IOException()
        return uri
    }

    /** Keep incomplete bytes under another name so a deterministic CSV can be staged again. */
    fun resume(dir: Uri, file: String, base: String?, target: String): String? {
        val next = "${file.substringBefore('.')}-${base ?: "new"}-$target.${file.substringAfter('.')}"
        val actual = digest(dir, file)
        if (actual == base) {
            val staged = digest(dir, next) ?: return base
            if (staged != target) {
                move(dir, next, "Interrupted-$staged-${System.currentTimeMillis()}.part", staged)
                return base
            }
        }
        publish(dir, file, base, target, null)
        return target
    }

    /** Only resume the exact old/new pair recorded before the first rename. */
    fun publish(dir: Uri, file: String, base: String?, target: String, bytes: ByteArray?) {
        val stem = file.substringBefore('.')
        val ext = file.substringAfter('.')
        val next = "$stem-${base ?: "new"}-$target.$ext"
        val old = "$stem-$base.previous.$ext"
        val files = children(dir)
        val actual = files[file]?.let { read(it).sha256() }
        if (actual != target) {
            if (actual != base && !(actual == null && base != null && files[old]?.let { read(it).sha256() } == base)) conflict()
            if (next !in files) {
                if (bytes == null || bytes.sha256() != target) conflict()
                stage(dir, next, bytes)
            }
            if (read(children(dir)[next] ?: conflict()).sha256() != target) conflict()
            if (actual != null) move(dir, file, old, actual)
            move(dir, next, file, target)
        }
        if (base != null && base != target) delete(dir, old, base)
    }

    fun digest(dir: Uri, label: String) = children(dir)[label]?.let { read(it).sha256() }

    fun verify(dir: Uri, label: String, digest: String?) {
        if (this.digest(dir, label) != digest) conflict()
    }
}
