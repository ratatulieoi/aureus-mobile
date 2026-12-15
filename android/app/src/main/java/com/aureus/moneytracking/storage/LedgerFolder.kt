package com.aureus.moneytracking.storage

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document
import com.aureus.moneytracking.contract.BackupPreview
import com.aureus.moneytracking.domain.BackupCodec
import com.aureus.moneytracking.platform.readBackupBytes
import java.io.IOException

internal const val DATA = "Data.aureus"
internal const val REPORT = "Transaksi.csv"
internal class FolderProblem(message: String) : IOException(message)
internal data class FolderBook(val preview: BackupPreview, val revision: String, val name: String, val base: String? = null)

/** SAF has no atomic replace. Stage and reread before moving the last verified file aside. */
internal class LedgerFolder(private val resolver: ContentResolver, val tree: Uri) {
    private val root = Documents.buildDocumentUriUsingTree(tree, Documents.getTreeDocumentId(tree))
    private val pending = Regex("Data-(new|[a-f0-9]{64})-([a-f0-9]{64})\\.aureus")
    private val previous = Regex("Data-([a-f0-9]{64})\\.previous\\.aureus")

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

    fun directory(make: Boolean): Uri {
        if (name(root) == "Aureus") return root
        val entries = children(root)
        if (DATA in entries || entries.keys.any { pending.matches(it) || previous.matches(it) }) return root
        return entries["Aureus"] ?: if (make) create(root, Document.MIME_TYPE_DIR, "Aureus") else missing()
    }

    private fun missing(): Nothing = throw FolderProblem("Data.aureus tidak ditemukan. Pilih folder yang berisi data Aureus.")
    private fun conflict(): Nothing = throw FolderProblem("Data di folder berubah. Pilih Buka data dari folder untuk memeriksanya atau simpan data perangkat ke folder lain.")

    private fun create(parent: Uri, mime: String, label: String): Uri {
        val uri = Documents.createDocument(resolver, parent, mime, label) ?: throw IOException()
        if (name(uri) != label || children(parent)[label] != uri) throw IOException()
        return uri
    }

    private fun read(uri: Uri): ByteArray = resolver.openInputStream(uri)?.use(::readBackupBytes) ?: throw IOException()

    private fun book(label: String, uri: Uri): FolderBook {
        val bytes = read(uri)
        return FolderBook(BackupCodec.decode(bytes.decodeToString(throwOnInvalidSequence = true).removePrefix("\uFEFF")), bytes.sha256(), label)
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

    fun open(dir: Uri): FolderBook {
        val files = children(dir)
        val current = files[DATA]?.let { book(DATA, it) }
        val stages = stages(files)
        val backups = files.keys.filter { previous.matches(it) }
        if (stages.size > 1 || backups.size > 1) conflict()
        val old = backups.singleOrNull()?.let { label ->
            book(label, files.getValue(label)).also { if (it.revision != previous.matchEntire(label)!!.groupValues[1]) conflict() }
        }
        val base = current ?: old
        val label = stages.singleOrNull() ?: return base ?: missing()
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

    fun ensureNew(dir: Uri) {
        val names = children(dir).keys
        if (names.any { it.equals(DATA, true) || it.equals(REPORT, true) || pending.matches(it) || previous.matches(it) }) {
            throw FolderProblem("Folder ini sudah berisi data atau laporan. Pilih folder kosong atau gunakan Buka data dari folder.")
        }
    }

    private fun move(dir: Uri, from: String, to: String, digest: String) {
        val files = children(dir)
        val source = files[from] ?: conflict()
        if (to in files || read(source).sha256() != digest) conflict()
        val moved = Documents.renameDocument(resolver, source, to) ?: throw IOException()
        if (children(dir)[to] != moved || read(moved).sha256() != digest) conflict()
    }

    private fun delete(dir: Uri, label: String, digest: String) {
        val uri = children(dir)[label] ?: return
        if (read(uri).sha256() != digest) conflict()
        if (!Documents.deleteDocument(resolver, uri)) throw IOException()
    }

    private fun stage(dir: Uri, label: String, bytes: ByteArray) {
        val uri = create(dir, if (label.endsWith(".csv")) "text/csv" else "application/octet-stream", label)
        resolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: throw IOException()
        if (!read(uri).contentEquals(bytes)) throw IOException()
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
