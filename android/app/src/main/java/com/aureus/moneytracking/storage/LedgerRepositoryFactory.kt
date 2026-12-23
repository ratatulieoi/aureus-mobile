package com.aureus.moneytracking.storage

import android.content.Context
import com.aureus.moneytracking.contract.LedgerRepository
import com.aureus.moneytracking.contract.LedgerSnapshot

/** Only the demo application supplies a non-empty ledger on first foreground launch. */
internal interface InitialLedgerProvider {
    fun initialLedger(): LedgerSnapshot
}

object LedgerRepositoryFactory {
    @Volatile private var instance: LedgerRepository? = null
    fun create(context: Context): LedgerRepository = instance ?: synchronized(this) {
        instance ?: AtomicLedgerRepository(context.applicationContext).also { instance = it }
    }
}
