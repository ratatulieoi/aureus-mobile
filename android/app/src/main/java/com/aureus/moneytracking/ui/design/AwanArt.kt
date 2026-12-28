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
import androidx.compose.ui.platform.LocalConfiguration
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
    val resource = artwork[id] ?: R.drawable.awan_other
    val nightArt = LocalNightArt.current
    if (nightArt == null || id == "aureus") {
        Image(painterResource(resource), null, modifier, contentScale = ContentScale.FillBounds)
    } else {
        Image(nightArt(resource), null, modifier, contentScale = ContentScale.FillBounds)
    }
}

internal data class CategoryTone(val day: Color, val night: Color, val edge: Color)

private val slate = CategoryTone(Color(0xFFFFEFC9), Color(0xFF304264), Color(0xFF3F557C))
private val blue = CategoryTone(Color(0xFFDCEFFF), Color(0xFF23486C), Color(0xFF305C85))
private val teal = CategoryTone(Color(0xFFD8F3E8), Color(0xFF1D4657), Color(0xFF285C70))
private val indigo = CategoryTone(Color(0xFFFFE2D3), Color(0xFF303B5D), Color(0xFF42517D))
private val steel = CategoryTone(Color(0xFFECEEFA), Color(0xFF243D5A), Color(0xFF334E6C))
private val fallback = steel.copy(day = Color(0xFFE7EDF2))
internal val mistTiles = listOf(slate, blue, teal, indigo, steel)

internal fun categoryTone(id: String): CategoryTone = when (id) {
    "coffee", "meal", "coin", "car", "tools", "sport", "sparkle", "tag", "key", "bulb", "groceries", "bread", "dining", "taxi", "power" -> slate
    "train", "scooter", "cloud", "chart", "transfer", "phone", "book", "banking", "camera", "globe", "water", "shirt", "people", "parking", "flight", "laundry", "wifi", "dental" -> blue
    "bag", "music", "cash", "bicycle", "laptop", "game", "leaf", "shield", "basket", "fruit", "cleaning", "medicine", "toll", "rent" -> teal
    "home", "movie", "health", "gift", "fuel", "briefcase", "heart", "pin", "paw", "parcel", "takeaway", "beauty", "hotel", "baby", "furniture" -> indigo
    "other", "bill", "card", "bus", "clock", "flag", "target", "snack", "fitness", "haircut", "repair" -> steel
    else -> fallback
}

@Composable
fun ArtBadge(id: String, modifier: Modifier = Modifier) {
    val tone = categoryTone(id)
    val color = if (isNight) tone.night else tone.day
    Box(modifier.size(44.dp).background(color, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) {
        AwanArt(id, Modifier.fillMaxSize(.79f))
    }
}

private val groupColors = listOf(
    Color(0xFFE0EFFF), Color(0xFFFFF0D2), Color(0xFFDAF3E7), Color(0xFFF3EAFA),
    Color(0xFFFFE8DC), Color(0xFFDCEFFF), Color(0xFFFFF0D2),
)

@Composable
private fun ArtTile(id: String, selected: Boolean, modifier: Modifier, label: String? = null, tile: Color? = null, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(if (tile != null) 14.dp else 16.dp)
    val background = when {
        isNight && selected -> Mist.selection
        isNight && tile != null -> categoryTone(id).night
        else -> tile ?: if (selected) Color(0xFFDEF0FF) else Color.Transparent
    }
    val mark = if (isNight) Mist.selectionBorder else Ink
    val tap = rememberTapSound()
    Box(modifier.clip(shape).background(background).then(if (selected) Modifier.border(2.dp, mark, shape) else Modifier)
        .selectable(selected, null, PressIndication, role = Role.RadioButton) {
            if (!selected) tap()
            onSelect()
        }, contentAlignment = Alignment.Center) {
        if (label == null) {
            AwanArt(id, Modifier.fillMaxHeight(.82f).aspectRatio(1f))
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ArtBadge(id)
                Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
            }
        }
        if (selected) Icon(Icons.Rounded.Check, null, Modifier.align(Alignment.TopEnd).padding(2.dp)
            .background(mark, CircleShape).size(if (tile == null) 18.dp else 16.dp).padding(2.dp),
            tint = if (isNight) MaterialTheme.colorScheme.onPrimary else Color.White)
    }
}

@Composable
fun ArtChooser(current: String?, onSelect: (String) -> Unit) {
    val compact = LocalConfiguration.current.screenHeightDp <= 740
    val gap = (LocalConfiguration.current.screenWidthDp * .0125f).coerceIn(4f, 7f).dp
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = ((maxWidth + gap) / (44.dp + gap)).toInt().coerceIn(1, 6)
        val size = if (compact) 44.dp else (maxWidth - gap * (columns - 1)) / columns
        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            iconGroups.forEachIndexed { index, (group, icons) ->
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    Text(group, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    icons.chunked(columns).forEach { line ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                            line.forEach { (id, description) ->
                                ArtTile(id, id == current, Modifier.weight(1f).height(size).semantics { contentDescription = description },
                                    tile = groupColors[index]) { onSelect(id) }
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
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEach { name ->
                    ArtTile(categoryArt(snapshot, name, type), name == selected, Modifier.weight(1f), name) { onSelect(name) }
                }
                repeat(3 - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
