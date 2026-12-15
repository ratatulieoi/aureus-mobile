package com.aureus.moneytracking.ui.design

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import com.aureus.moneytracking.contract.LedgerSnapshot
import com.aureus.moneytracking.contract.TransactionType

private val artwork = mapOf(
    "meal" to R.drawable.awan_meal,
    "coffee" to R.drawable.awan_coffee,
    "dining" to R.drawable.awan_dining,
    "takeaway" to R.drawable.awan_takeaway,
    "groceries" to R.drawable.awan_groceries,
    "bag" to R.drawable.awan_bag,
    "snack" to R.drawable.awan_snack,
    "bread" to R.drawable.awan_bread,
    "fruit" to R.drawable.awan_fruit,
    "basket" to R.drawable.awan_basket,
    "shirt" to R.drawable.awan_shirt,
    "parcel" to R.drawable.awan_parcel,
    "scooter" to R.drawable.awan_scooter,
    "car" to R.drawable.awan_car,
    "train" to R.drawable.awan_train,
    "bus" to R.drawable.awan_bus,
    "bicycle" to R.drawable.awan_bicycle,
    "fuel" to R.drawable.awan_fuel,
    "parking" to R.drawable.awan_parking,
    "toll" to R.drawable.awan_toll,
    "repair" to R.drawable.awan_repair,
    "taxi" to R.drawable.awan_taxi,
    "flight" to R.drawable.awan_flight,
    "hotel" to R.drawable.awan_hotel,
    "home" to R.drawable.awan_home,
    "rent" to R.drawable.awan_rent,
    "power" to R.drawable.awan_power,
    "water" to R.drawable.awan_water,
    "wifi" to R.drawable.awan_wifi,
    "bill" to R.drawable.awan_bill,
    "furniture" to R.drawable.awan_furniture,
    "laundry" to R.drawable.awan_laundry,
    "cleaning" to R.drawable.awan_cleaning,
    "tools" to R.drawable.awan_tools,
    "bulb" to R.drawable.awan_bulb,
    "key" to R.drawable.awan_key,
    "health" to R.drawable.awan_health,
    "medicine" to R.drawable.awan_medicine,
    "dental" to R.drawable.awan_dental,
    "fitness" to R.drawable.awan_fitness,
    "beauty" to R.drawable.awan_beauty,
    "haircut" to R.drawable.awan_haircut,
    "people" to R.drawable.awan_people,
    "baby" to R.drawable.awan_baby,
    "paw" to R.drawable.awan_paw,
    "leaf" to R.drawable.awan_leaf,
    "heart" to R.drawable.awan_heart,
    "shield" to R.drawable.awan_shield,
    "coin" to R.drawable.awan_coin,
    "cash" to R.drawable.awan_cash,
    "card" to R.drawable.awan_card,
    "banking" to R.drawable.awan_banking,
    "chart" to R.drawable.awan_chart,
    "target" to R.drawable.awan_target,
    "briefcase" to R.drawable.awan_briefcase,
    "laptop" to R.drawable.awan_laptop,
    "book" to R.drawable.awan_book,
    "phone" to R.drawable.awan_phone,
    "cloud" to R.drawable.awan_cloud,
    "clock" to R.drawable.awan_clock,
    "music" to R.drawable.awan_music,
    "movie" to R.drawable.awan_movie,
    "game" to R.drawable.awan_game,
    "camera" to R.drawable.awan_camera,
    "sport" to R.drawable.awan_sport,
    "gift" to R.drawable.awan_gift,
    "sparkle" to R.drawable.awan_sparkle,
    "flag" to R.drawable.awan_flag,
    "tag" to R.drawable.awan_tag,
    "pin" to R.drawable.awan_pin,
    "globe" to R.drawable.awan_globe,
    "other" to R.drawable.awan_other,
    "bank" to R.drawable.awan_bank,
    "sky-puff" to R.drawable.awan_sky_puff,
    "sky-wisp" to R.drawable.awan_sky_wisp,
    "sky-ridge" to R.drawable.awan_sky_ridge,
    "sky-sun" to R.drawable.awan_sky_sun,
    "aureus" to R.drawable.awan_aureus,
    "account-wallet" to R.drawable.awan_account_wallet,
    "svc-auto" to R.drawable.awan_svc_auto,
    "svc-cycle" to R.drawable.awan_svc_cycle,
    "svc-tap" to R.drawable.awan_svc_tap,
    "flow-in" to R.drawable.awan_flow_in,
    "flow-out" to R.drawable.awan_flow_out,
    "transfer" to R.drawable.awan_transfer,
)

private val iconGroups = listOf(
    "Makan & belanja" to listOf(
        "meal" to "Makanan",
        "coffee" to "Minuman",
        "dining" to "Makan di luar",
        "takeaway" to "Pesan antar",
        "groceries" to "Belanja dapur",
        "bag" to "Belanja",
        "snack" to "Camilan",
        "bread" to "Roti",
        "fruit" to "Buah",
        "basket" to "Keranjang",
        "shirt" to "Pakaian",
        "parcel" to "Paket",
    ),
    "Transportasi & perjalanan" to listOf(
        "scooter" to "Motor",
        "car" to "Mobil",
        "train" to "Kereta",
        "bus" to "Bus",
        "bicycle" to "Sepeda",
        "fuel" to "Bahan bakar",
        "parking" to "Parkir",
        "toll" to "Tol",
        "repair" to "Servis kendaraan",
        "taxi" to "Taksi",
        "flight" to "Pesawat",
        "hotel" to "Penginapan",
    ),
    "Rumah & tagihan" to listOf(
        "home" to "Rumah",
        "rent" to "Sewa",
        "power" to "Listrik",
        "water" to "Air",
        "wifi" to "Internet",
        "bill" to "Tagihan",
        "furniture" to "Perabot",
        "laundry" to "Binatu",
        "cleaning" to "Kebersihan",
        "tools" to "Peralatan",
        "bulb" to "Lampu",
        "key" to "Kunci",
    ),
    "Kesehatan & keluarga" to listOf(
        "health" to "Kesehatan",
        "medicine" to "Obat",
        "dental" to "Gigi",
        "fitness" to "Kebugaran",
        "beauty" to "Perawatan",
        "haircut" to "Potong rambut",
        "people" to "Keluarga",
        "baby" to "Bayi",
        "paw" to "Hewan",
        "leaf" to "Tanaman",
        "heart" to "Donasi",
        "shield" to "Asuransi",
    ),
    "Keuangan & kerja" to listOf(
        "coin" to "Koin",
        "cash" to "Uang tunai",
        "card" to "Kartu",
        "banking" to "Bank",
        "chart" to "Investasi",
        "target" to "Target",
        "briefcase" to "Kerja",
        "laptop" to "Laptop",
        "book" to "Pendidikan",
        "phone" to "Ponsel",
        "cloud" to "Penyimpanan",
        "clock" to "Waktu",
    ),
    "Hobi & hiburan" to listOf(
        "music" to "Musik",
        "movie" to "Film",
        "game" to "Gim",
        "camera" to "Kamera",
        "sport" to "Olahraga",
        "gift" to "Hadiah",
    ),
    "Umum" to listOf(
        "sparkle" to "Bintang",
        "flag" to "Bendera",
        "tag" to "Label",
        "pin" to "Lokasi",
        "globe" to "Dunia",
        "other" to "Lainnya",
    ),
)

private val defaults = mapOf(
    "Makanan & Minuman" to "meal",
    "Transportasi" to "scooter",
    "Belanja" to "bag",
    "Tagihan" to "bill",
    "Kesehatan" to "health",
    "Hiburan" to "movie",
    "Pendidikan" to "book",
    "Rumah Tangga" to "home",
    "Komunikasi" to "phone",
    "Lainnya" to "other",
    "Gaji" to "coin",
    "Bonus" to "gift",
    "Penjualan" to "bag",
    "Investasi" to "chart",
    "Freelance" to "bill",
    "Pemasukan Lain" to "coin",
    "Langganan" to "bill",
    "Transfer" to "transfer",
    "Biaya transfer" to "transfer",
)

fun categoryArt(snapshot: LedgerSnapshot, category: String, type: TransactionType): String {
    val prefix = if (type == TransactionType.INCOME) "in:" else "out:"
    return snapshot.categoryIcons[prefix + category] ?: defaults[category] ?: "other"
}

@Composable
fun AwanArt(id: String, modifier: Modifier = Modifier) {
    Image(painterResource(artwork[id] ?: R.drawable.awan_other), null, modifier, contentScale = ContentScale.FillBounds)
}

@Composable
fun ArtBadge(id: String, modifier: Modifier = Modifier) {
    val color = when (id) {
        "coffee", "meal", "coin", "car", "tools", "sport", "sparkle", "tag", "key", "bulb", "groceries", "bread", "dining", "taxi", "power" -> Color(0xFFFFEFC9)
        "train", "scooter", "cloud", "chart", "transfer", "phone", "book", "banking", "camera", "globe", "water", "shirt", "people", "parking", "flight", "laundry", "wifi", "dental" -> Color(0xFFDCEFFF)
        "bag", "music", "cash", "bicycle", "laptop", "game", "leaf", "shield", "basket", "fruit", "cleaning", "medicine", "toll", "rent" -> Color(0xFFD8F3E8)
        "home", "movie", "health", "gift", "fuel", "briefcase", "heart", "pin", "paw", "parcel", "takeaway", "beauty", "hotel", "baby", "furniture" -> Color(0xFFFFE2D3)
        "other", "bill", "card", "bus", "clock", "flag", "target", "snack", "fitness", "haircut", "repair" -> Color(0xFFECEEFA)
        else -> Color(0xFFE7EDF2)
    }
    Box(modifier.size(44.dp).background(color, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        AwanArt(id, Modifier.fillMaxSize(.79f))
    }
}

@Composable
private fun ArtTile(id: String, selected: Boolean, modifier: Modifier, label: String?, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    val selection = if (selected) Modifier.background(Color(0xFFDEF0FF), shape).border(2.dp, Ink, shape) else Modifier
    Box(modifier.clip(shape).then(selection).selectable(selected, role = Role.RadioButton, onClick = onSelect)) {
        Column(Modifier.fillMaxWidth().padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ArtBadge(id)
            if (label != null) Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.align(Alignment.TopEnd).padding(2.dp)
            .background(Ink, CircleShape).size(18.dp).padding(2.dp), tint = Color.White)
    }
}

@Composable
fun ArtChooser(current: String?, onSelect: (String) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((group, icons) in iconGroups) {
            Text(group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val columns = (maxWidth / 52.dp).toInt().coerceIn(1, 6)
                Column {
                    icons.chunked(columns).forEach { line ->
                        Row(Modifier.fillMaxWidth()) {
                            line.forEach { (id, description) ->
                                ArtTile(id, id == current, Modifier.weight(1f).semantics { contentDescription = description }, null) { onSelect(id) }
                            }
                            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryGrid(snapshot: LedgerSnapshot, type: TransactionType, categories: List<String>, selected: String?, onSelect: (String) -> Unit) {
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.chunked(3).forEach { line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                line.forEach { name ->
                    ArtTile(categoryArt(snapshot, name, type), name == selected, Modifier.weight(1f), name) { onSelect(name) }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
