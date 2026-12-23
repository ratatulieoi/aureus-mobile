package com.aureus.moneytracking.demo

import android.app.Application
import com.aureus.moneytracking.contract.*
import com.aureus.moneytracking.contract.TransactionType.*
import com.aureus.moneytracking.domain.Categories
import com.aureus.moneytracking.storage.InitialLedgerProvider
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.random.Random

internal class DemoApplication : Application(), InitialLedgerProvider {
    override fun initialLedger(): LedgerSnapshot = sampleLedger(ZonedDateTime.now())
}

private fun sampleLedger(now: ZonedDateTime): LedgerSnapshot {
    val today = now.toLocalDate()
    val first = today.withDayOfMonth(1).minusMonths(11)
    val random = Random(42)
    val rows = mutableListOf<Transaction>()
    val checks = mutableSetOf<LocalDate>()
    val food = "Makanan & Minuman"
    val accounts = listOf(
        MoneyAccount(DEFAULT_ACCOUNT_ID, "Tunai", 850_000),
        MoneyAccount("bank", "BCA", 5_400_000),
        MoneyAccount("wallet", "GoPay", 320_000),
        MoneyAccount("savings", "Tabungan liburan", 3_000_000),
        MoneyAccount("card", "Kartu kredit", -420_000),
    )
    val defaults = Categories.defaults()
    val categories = CategoryCatalog(
        defaults.income + listOf("Freelance", "Penjualan", "Investasi"),
        defaults.expense + listOf("Kesehatan", "Hiburan", "Pendidikan", "Komunikasi", "Olahraga", "Hadiah", "Kopi"),
    )
    val meals = listOf("Nasi ayam bakar", "Soto Betawi", "Bakso Malang", "Gado-gado", "Makan siang di kantin", "Nasi Padang")
    val rides = listOf("KRL ke kantor", "TransJakarta", "Ojek ke stasiun", "MRT pulang kerja")
    var day = first
    while (day <= today) {
        val n = day.dayOfMonth
        val weekend = day.dayOfWeek.value >= 6
        val daysAgo = ChronoUnit.DAYS.between(day, today)
        // Imported entries for today leave the manual daily check-in available to try.
        fun add(hour: Int, amount: Long, category: String?, note: String, account: String = "bank",
                type: TransactionType = EXPENSE, to: String? = null, fee: Long = 0) {
            val at = day.atTime(hour, random.nextInt(60)).atZone(now.zone).toInstant()
                .coerceAtMost(now.toInstant()).truncatedTo(ChronoUnit.MILLIS)
            rows += Transaction("sample-${rows.size}", type, amount, category, note, at, account, to, fee,
                recordedOn = day.takeUnless { type == TRANSFER || day == today })
        }
        when (n) {
            1 -> {
                add(8, 9_500_000, "Gaji", "Gaji bulanan", type = INCOME)
                add(9, 1_250_000, TRANSFER_CATEGORY, "Tabungan perjalanan", type = TRANSFER, to = "savings", fee = 2_500)
                add(11, 2_300_000, "Tagihan", "Sewa apartemen")
            }
            3 -> add(10, 325_000, "Tagihan", "Listrik dan air")
            5 -> add(14, 750_000, TRANSFER_CATEGORY, "Tarik tunai", type = TRANSFER, to = DEFAULT_ACCOUNT_ID)
            7 -> add(12, 95_000, "Komunikasi", "Paket data bulanan")
            9 -> add(16, 850_000, "Freelance", "Desain kemasan kopi", type = INCOME)
            11 -> add(20, 180_000, "Belanja", "Kemeja kerja", "card")
            12 -> add(18, 62_500, "Kesehatan", "Vitamin dan obat")
            13 -> add(17, 115_000, "Pendidikan", "Buku desain grafis")
            14 -> add(15, 275_000, "Penjualan", "Jual meja bekas", type = INCOME)
            15 -> add(10, 420_000, TRANSFER_CATEGORY, "Bayar kartu kredit", type = TRANSFER, to = "card")
            16 -> add(18, 150_000, "Hadiah", "Kado ulang tahun")
            18 -> add(9, 45_000, "Investasi", "Bunga tabungan", "savings", INCOME)
            19 -> add(19, 98_000, null, "Pembelian di pasar malam")
            20 -> if (day.monthValue % 3 == 0) add(11, 1_500_000, "Bonus", "Bonus triwulan", type = INCOME)
            22 -> add(14, 345_000, "Belanja", "Sepatu lari", "card")
            25 -> add(20, 250_000, "Hiburan", "Tiket konser")
            28 -> add(11, 350_000, "Freelance", "Ilustrasi sampul", type = INCOME)
        }
        if (n == 1 || n == 10 || n == 21) {
            add(7, 500_000, TRANSFER_CATEGORY, "Isi saldo GoPay", type = TRANSFER, to = "wallet", fee = 1_000)
        }
        if (n in listOf(6, 17, 26) && daysAgo > 6) {
            if (n != 26 || daysAgo < 18) checks += day
        } else {
            add(12, random.nextLong(18, 52) * 1_000, food, meals.random(random), if (n % 3 == 0) DEFAULT_ACCOUNT_ID else "bank")
            if (weekend) {
                add(9, random.nextLong(70, 160) * 1_000, "Rumah Tangga", "Belanja mingguan di pasar")
                if (day.dayOfWeek.value == 6) add(19, 85_000, "Hiburan", "Nonton bioskop")
                else add(16, 45_000, "Olahraga", "Sewa lapangan bulu tangkis", DEFAULT_ACCOUNT_ID)
            } else {
                add(8, random.nextLong(6, 22) * 1_000, "Transportasi", rides.random(random), "wallet")
            }
            if (n % 2 == 0 || day == today) add(15, 24_000, "Kopi", "Es kopi susu", "wallet")
            if (n % 4 == 1) add(19, random.nextLong(34, 86) * 1_000, food, "Makan malam bersama teman")
        }
        day = day.plusDays(1)
    }
    val subscriptions = sampleSubscriptions(today)
    subscriptions.forEach { sub ->
        var due = sub.startDate
        while (due < sub.nextPaymentDate && due <= today && sub.amount > 0) {
            val label = if (due == sub.startDate) "Langganan Baru" else "Perpanjangan"
            rows += Transaction("renewal_${sub.id}_$due", EXPENSE, sub.amount, "Langganan", "$label: ${sub.name}",
                due.atStartOfDay(now.zone).toInstant(), sub.accountId, subscriptionId = sub.id)
            due = due.plusDays(sub.cycleDays.toLong())
        }
    }
    return LedgerSnapshot(
        transactions = rows.sortedByDescending { it.date }, accounts = accounts, categories = categories,
        categoryIcons = mapOf("out:Kopi" to "coffee", "out:Olahraga" to "sport", "out:Hadiah" to "gift", "in:Freelance" to "laptop"),
        checkIns = checks,
        templates = listOf(
            TransactionTemplate("coffee", EXPENSE, 24_000, "Kopi", "Es kopi susu", "wallet"),
            TransactionTemplate("commute", EXPENSE, 12_000, "Transportasi", "KRL ke kantor", "wallet"),
            TransactionTemplate("lunch", EXPENSE, 32_000, food, "Makan siang"),
            TransactionTemplate("groceries", EXPENSE, 125_000, "Rumah Tangga", "Belanja mingguan", "bank"),
            TransactionTemplate("topup", TRANSFER, 500_000, TRANSFER_CATEGORY, "Isi saldo GoPay", "bank", "wallet", 1_000),
            TransactionTemplate("project", INCOME, 850_000, "Freelance", "Proyek desain", "bank"),
        ),
        budgets = listOf(
            CategoryBudget(food, 1_650_000), CategoryBudget("Transportasi", 550_000),
            CategoryBudget("Kopi", 180_000), CategoryBudget("Belanja", 450_000),
            CategoryBudget("Rumah Tangga", 1_200_000), CategoryBudget("Langganan", 650_000),
            CategoryBudget("Kesehatan", 400_000), CategoryBudget("Tagihan", 2_500_000),
        ),
        subscriptions = subscriptions,
        notifications = listOf(
            AppNotification("monthly", "Tagihan {name}", "Siapkan Rp {amount} untuk {name}.", 3, "08:15",
                listOf("music", "movies", "storage", "wifi", "gym")),
            AppNotification("today", "Bayar {name} hari ini", "Periksa saldo sebelum memperpanjang {name}.", 0, "17:45",
                listOf("news", "language")),
            AppNotification("plan", "Rencanakan tagihan", "Cek kembali jadwal langganan.", 7, "12:30", emptyList()),
        ),
        notificationPreferences = NotificationPreferences(false), dailyReminder = false,
    )
}

private fun sampleSubscriptions(today: LocalDate): List<Subscription> {
    fun service(id: String, name: String, amount: Long, inDays: Long, color: String, icon: String?,
                manual: Boolean = false, paused: Boolean = false, cycle: Int = 30, payments: Int = 6): Subscription {
        val next = today.plusDays(inDays)
        return Subscription(id, name, amount, next.minusDays(cycle.toLong() * payments), cycle, next,
            "bg-$color-200 text-$color-800", "bank", manual, paused, icon)
    }
    return listOf(
        service("music", "Musik keluarga", 59_000, 0, "green", "music", manual = true),
        service("movies", "Film dan serial", 65_000, 1, "red", "movie"),
        service("storage", "Penyimpanan awan", 29_000, 3, "blue", "cloud"),
        service("wifi", "Internet rumah", 325_000, 3, "yellow", "wifi", manual = true),
        service("gym", "Studio kebugaran", 195_000, 8, "pink", "fitness"),
        service("news", "Koran digital", 45_000, -3, "blue", null, manual = true),
        service("language", "Kelas bahasa", 125_000, 6, "purple", "book", manual = true, payments = 0),
        service("games", "Game bulanan", 75_000, 12, "green", "game", paused = true),
        service("notes", "Catatan gratis", 0, 5, "yellow", null, cycle = 14),
    )
}
