package com.aureus.moneytracking.storage

import android.content.Context
import com.aureus.moneytracking.contract.LedgerRepository

object LedgerRepositoryFactory {
    @Volatile private var instance: LedgerRepository? = null
    fun create(context: Context): LedgerRepository = instance ?: synchronized(this) {
        instance ?: AtomicLedgerRepository(context.applicationContext).also { instance = it }
    }
}
