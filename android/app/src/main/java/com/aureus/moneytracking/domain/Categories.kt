package com.aureus.moneytracking.domain

import com.aureus.moneytracking.contract.*
import java.text.Normalizer

internal object Categories {
    fun defaults() = CategoryCatalog(
        income = immutable(listOf("Gaji", "Bonus", "Penjualan", "Investasi", "Freelance", "Pemasukan Lain")),
        expense = immutable(listOf("Makanan & Minuman", "Transportasi", "Belanja", "Tagihan", "Kesehatan", "Hiburan", "Pendidikan", "Rumah Tangga", "Komunikasi", "Lainnya")),
    )
    fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC).replace(JS_SPACE, " ").jsTrim()
    fun list(catalog: CategoryCatalog, type: TransactionType): List<String> = if (type == TransactionType.INCOME) catalog.income else catalog.expense
    fun replace(catalog: CategoryCatalog, type: TransactionType, names: List<String>): CategoryCatalog =
        if (type == TransactionType.INCOME) catalog.copy(income = immutable(names)) else catalog.copy(expense = immutable(names))

    fun add(catalog: CategoryCatalog, type: TransactionType, value: String): CategoryCatalog {
        val name = normalize(value)
        requiredText(name, "category", 100)
        if (type == TransactionType.EXPENSE && name.folded() == "langganan") invalid("category", "Kategori Langganan dikelola otomatis")
        if (list(catalog, type).any { it.folded() == name.folded() }) invalid("category", "Kategori ini sudah ada")
        return replace(catalog, type, list(catalog, type) + name)
    }

    fun validateDraft(draft: TransactionDraft, catalog: CategoryCatalog, original: Transaction?) {
        if (draft.amount !in 1..MAX_AMOUNT) invalid("amount", "jumlah harus Rupiah bulat positif sampai $MAX_AMOUNT")
        val category = requiredText(draft.category, "category", 100)
        requiredText(draft.description, "description", 500)
        val retained = original != null && original.type == draft.type && original.category == category
        if (!retained && category !in list(catalog, draft.type)) invalid("category", "pilih kategori yang masih tersedia untuk tipe ini")
    }
}
