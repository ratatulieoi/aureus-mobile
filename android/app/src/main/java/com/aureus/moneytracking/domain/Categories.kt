package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.text.Normalizer

internal object Categories {
    fun starter() = CategoryCatalog(
        income = immutable(listOf("Gaji", "Bonus")),
        expense = immutable(listOf("Makanan & Minuman", "Transportasi", "Belanja", "Tagihan", "Rumah Tangga")),
    )

    fun defaults() = CategoryCatalog(
        income = immutable(listOf("Gaji", "Bonus", "Penjualan", "Investasi", "Freelance", "Pemasukan Lain")),
        expense = immutable(listOf(
            "Makanan & Minuman", "Transportasi", "Belanja", "Tagihan", "Kesehatan", "Hiburan",
            "Pendidikan", "Rumah Tangga", "Komunikasi", "Lainnya",
        )),
    )

    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .replace(JS_SPACE, " ").jsTrim()

    fun list(catalog: CategoryCatalog, type: TransactionType): List<String> = when (type) {
        TransactionType.INCOME -> catalog.income
        TransactionType.EXPENSE -> catalog.expense
        TransactionType.TRANSFER -> listOf(TRANSFER_CATEGORY)
    }

    fun replace(catalog: CategoryCatalog, type: TransactionType, names: List<String>): CategoryCatalog {
        validateNames(type, names)
        return when (type) {
            TransactionType.INCOME -> catalog.copy(income = immutable(names))
            TransactionType.EXPENSE -> catalog.copy(expense = immutable(names))
            TransactionType.TRANSFER -> invalid("category", "kategori transfer tidak dapat diubah")
        }
    }

    fun add(catalog: CategoryCatalog, type: TransactionType, value: String): CategoryCatalog {
        val name = normalize(value)
        checkReserved(type, name)
        return replace(catalog, type, list(catalog, type) + name)
    }

    private fun checkReserved(type: TransactionType, name: String) {
        if (name.folded() == UNCATEGORIZED.folded()) invalid("category", "Nama $UNCATEGORIZED dikelola otomatis")
        // A web catalog may already contain this name. Keep it on import but reserve it for new catalogs.
        if (type == TransactionType.EXPENSE && name.folded() == TRANSFER_FEE_CATEGORY.folded()) {
            invalid("category", "Kategori $TRANSFER_FEE_CATEGORY dikelola otomatis")
        }
    }

    fun save(snapshot: LedgerSnapshot, type: TransactionType, oldName: String?, value: String, icon: String): LedgerSnapshot {
        val name = normalize(value)
        val catalog = if (oldName == null) add(snapshot.categories, type, name) else {
            val names = list(snapshot.categories, type).toMutableList()
            val index = names.indexOf(oldName)
            if (index < 0) invalid("category", "kategori tidak ditemukan")
            if (name != oldName) {
                checkReserved(type, name)
                if (type == TransactionType.EXPENSE && snapshot.budgets.any { it.category == oldName }) {
                    invalid("category", "hapus anggaran kategori ini terlebih dahulu")
                }
            }
            names[index] = name
            replace(snapshot.categories, type, names)
        }
        val key = if (type == TransactionType.INCOME) "in:$name" else "out:$name"
        return snapshot.copy(categories = catalog, categoryIcons = snapshot.categoryIcons + (key to icon))
    }

    fun validateNames(type: TransactionType, names: List<String>) {
        val seen = mutableSetOf<String>()
        names.forEachIndexed { index, name ->
            val path = "categories.${type.name.lowercase()}[$index]"
            requiredText(name, path, 100)
            if (normalize(name) != name) invalid(path, "nama kategori belum dinormalisasi")
            val key = name.folded()
            if (type == TransactionType.EXPENSE && key == "langganan") invalid(path, "Kategori Langganan dikelola otomatis")
            if (!seen.add(key)) invalid(path, "Kategori ini sudah ada")
        }
    }

    fun validateDraft(draft: TransactionDraft, catalog: CategoryCatalog, original: Transaction?) {
        val category = draft.category.jsTrim()
        validateEntry(
            draft.type, draft.amount, category, draft.description.jsTrim(), draft.accountId,
            draft.toAccountId, draft.fee, "transaction",
        )
        if (original != null && original.type == draft.type && original.category == category) return
        if (category !in list(catalog, draft.type)) invalid("category", "pilih kategori yang masih tersedia untuk tipe ini")
    }
}
