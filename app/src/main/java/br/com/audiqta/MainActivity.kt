package br.com.audiqta

import android.os.Bundle
import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import org.json.JSONObject
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.io.File

private data class PriceEntry(
    val id: Long,
    val product: String,
    val price: Double,
    val store: String,
    val date: String,
    val quantity: Int = 1
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val database = MarketDatabase(this)
        val prefs = getSharedPreferences("prices", MODE_PRIVATE)
        val entries = mutableStateListOf<PriceEntry>().apply { addAll(database.loadAll()) }
        // Importa os registros da versão inicial, que eram salvos como JSON.
        if (entries.isEmpty()) {
            val saved = runCatching { JSONArray(prefs.getString("entries", "[]")) }.getOrDefault(JSONArray())
            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue
                entries.add(PriceEntry(item.optLong("id"), item.optString("product"), item.optDouble("price"), item.optString("store"), item.optString("date"), item.optInt("quantity", 1)))
            }
            if (entries.isNotEmpty()) database.replaceAll(entries)
        }
        fun persist() {
            database.replaceAll(entries)
        }
        setContent {
            MaterialTheme(colorScheme = androidx.compose.material3.lightColorScheme(
                primary = Color(0xFF176B52), secondary = Color(0xFFF2A541), background = Color(0xFFF6F8F5)
            )) {
                PriceTracker(
                    entries,
                    ::persist,
                    { id -> entries.removeAll { it.id == id }; persist() }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PriceTracker(
    entries: List<PriceEntry>,
    persist: () -> Unit,
    remove: (Long) -> Unit
) {
    var product by remember { mutableStateOf("") }
    var price by remember { mutableStateOf("") }
    var quantity by remember { mutableStateOf("1") }
    var store by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var showForm by remember { mutableStateOf(false) }
    var showSummary by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf("") }
    val context = LocalContext.current
    var captureUri by remember { mutableStateOf<Uri?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val imageUri = captureUri
        if (!captured || imageUri == null) {
            scanMessage = "A captura foi cancelada."
        } else {
            scanMessage = "Lendo a etiqueta…"
            readLabel(context, imageUri) { recognizedProduct, recognizedPrice ->
                if (recognizedProduct.isNotBlank()) product = recognizedProduct
                if (recognizedPrice != null) price = recognizedPrice
                scanMessage = when {
                    recognizedProduct.isNotBlank() && recognizedPrice != null -> "Texto reconhecido: confira o produto e o preço antes de salvar."
                    recognizedProduct.isNotBlank() -> "Nome identificado; confira e informe o preço."
                    else -> "Não encontrei texto legível. Aproxime a câmera e tente outra foto."
                }
                captureFile?.delete()
            }
        }
    }
    val currency = remember { NumberFormat.getCurrencyInstance(Locale("pt", "BR")) }
    val visibleEntries = entries.filter { it.product.contains(query, ignoreCase = true) || it.store.contains(query, ignoreCase = true) }
    val total = entries.sumOf { it.price * it.quantity }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Audiqta", fontWeight = FontWeight.Bold) }) },
        floatingActionButton = {
            if (!showSummary) {
                FloatingActionButton(onClick = { showForm = !showForm }, containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White) {
                    Icon(Icons.Default.Add, contentDescription = "Adicionar preço")
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().background(Color(0xFFF6F8F5)).padding(padding).padding(horizontal = 20.dp)) {
            if (showSummary) {
                Spacer(Modifier.height(20.dp))
                Text("Compra finalizada", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text("Resumo de ${entries.size} ${if (entries.size == 1) "produto" else "produtos"}", color = Color(0xFF63736B))
                Spacer(Modifier.height(16.dp))
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFE6F2EC)), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text("TOTAL DA COMPRA", style = MaterialTheme.typography.labelLarge, color = Color(0xFF53645C))
                        Spacer(Modifier.height(6.dp))
                        Text(currency.format(total), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text("Itens da lista", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 12.dp)) {
                    items(entries, key = { "summary-${it.id}" }) { entry ->
                        Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(14.dp)).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.product, fontWeight = FontWeight.SemiBold)
                                Text(entry.store, style = MaterialTheme.typography.bodySmall, color = Color(0xFF63736B))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(currency.format(entry.price * entry.quantity), fontWeight = FontWeight.Bold)
                                Text("${entry.quantity} × ${currency.format(entry.price)}", style = MaterialTheme.typography.bodySmall, color = Color(0xFF63736B))
                            }
                        }
                    }
                }
                Button(onClick = { showSummary = false }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                    Text("Voltar para a lista")
                }
            } else {
            Spacer(Modifier.height(12.dp))
            Text("Acompanhe os preços da sua compra", style = MaterialTheme.typography.bodyLarge, color = Color(0xFF53645C))
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Buscar produto ou mercado") }, leadingIcon = { Icon(Icons.Default.Search, null) },
                singleLine = true, shape = RoundedCornerShape(16.dp)
            )
            if (showForm) {
                Spacer(Modifier.height(14.dp))
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Novo preço", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedButton(onClick = {
                            runCatching {
                                val directory = File(context.cacheDir, "label_scans").apply { mkdirs() }
                                val file = File.createTempFile("label_", ".jpg", directory)
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                                captureFile = file
                                captureUri = uri
                                cameraLauncher.launch(uri)
                            }.onFailure { scanMessage = "Não consegui abrir a câmera. Tente novamente." }
                        }, modifier = Modifier.fillMaxWidth()) {
                            Text("Ler etiqueta com a câmera")
                        }
                        if (scanMessage.isNotBlank()) Text(scanMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(product, { product = it }, Modifier.fillMaxWidth(), label = { Text("Produto") }, singleLine = true)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(price, { price = it }, Modifier.weight(2f), label = { Text("Preço unit. (R$)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                            OutlinedTextField(quantity, { value -> quantity = value.filter { it.isDigit() }.take(4) }, Modifier.weight(1f), label = { Text("Qtd.") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true)
                        }
                        OutlinedTextField(store, { store = it }, Modifier.fillMaxWidth(), label = { Text("Mercado") }, singleLine = true)
                        val previewPrice = price.replace(',', '.').toDoubleOrNull()
                        val previewQuantity = quantity.toIntOrNull()
                        if (previewPrice != null && previewQuantity != null && previewQuantity > 0) {
                            Text("Subtotal: ${currency.format(previewPrice * previewQuantity)}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                        }
                        Button(onClick = {
                            val amount = price.replace(',', '.').toDoubleOrNull()
                            val count = quantity.toIntOrNull()
                            if (product.isNotBlank() && amount != null && amount > 0 && count != null && count > 0) {
                                val date = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date())
                                (entries as? MutableList<PriceEntry>)?.add(0, PriceEntry(System.currentTimeMillis(), product.trim(), amount, store.trim().ifBlank { "Mercado não informado" }, date, count))
                                persist(); product = ""; price = ""; quantity = "1"; store = ""; showForm = false
                            }
                        }, modifier = Modifier.fillMaxWidth()) { Text("Salvar preço") }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Preços registrados", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${visibleEntries.size} itens", color = Color(0xFF63736B), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            if (visibleEntries.isEmpty()) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(20.dp)) {
                        Text(if (query.isBlank()) "Sua lista começa aqui" else "Nenhum preço encontrado", fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(if (query.isBlank()) "Toque em + para registrar o primeiro preço." else "Tente buscar por outro produto ou mercado.", color = Color(0xFF63736B))
                    }
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 90.dp)) {
                    items(visibleEntries, key = { it.id }) { entry ->
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 13.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(entry.product, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium)
                                        Text("${entry.quantity} × ${currency.format(entry.price)} · ${entry.store} · ${entry.date}", color = Color(0xFF63736B), style = MaterialTheme.typography.bodySmall)
                                    }
                                    Text(currency.format(entry.price * entry.quantity), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                    IconButton(onClick = { remove(entry.id) }) { Icon(Icons.Default.DeleteOutline, contentDescription = "Excluir preço", tint = Color(0xFF718078)) }
                                }
                            }
                        }
                    }
                    if (entries.isNotEmpty() && query.isBlank()) {
                        item(key = "finish-list") {
                            Button(onClick = { showSummary = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 20.dp)) {
                                Text("Finalizar lista · ${currency.format(total)}")
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

private fun readLabel(context: Context, uri: Uri, onResult: (String, String?) -> Unit) {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    val task = runCatching { InputImage.fromFilePath(context, uri) }.getOrElse {
        recognizer.close()
        onResult("", null)
        return
    }
    recognizer.process(task)
        .addOnSuccessListener { result ->
            val lines = result.textBlocks.flatMap { it.lines }
            val priceRegex = Regex("(?i)(?:R\\$\\s*)?(\\d{1,3}(?:[. ]\\d{3})*[,.]\\d{2}|\\d+[,.]\\d{2})")
            val priceLine = lines.filter { priceRegex.containsMatchIn(it.text) }
                .maxByOrNull { line -> (line.boundingBox?.height() ?: 0) + if (line.text.contains("R$", ignoreCase = true)) 20 else 0 }
            val rawPrice = priceLine?.let { priceRegex.find(it.text)?.groupValues?.getOrNull(1) }
            val price = rawPrice?.let { raw ->
                val normalized = if (raw.contains(',')) raw.replace(".", "").replace(',', '.') else raw
                normalized.toDoubleOrNull()?.toString()
            }
            val excludedWords = listOf("PRECO", "PREÇO", "POR", "UN.", "UNIDADE", "EMISSAO", "EMISSÃO", "VALIDADE", "OFERTA")
            val productLines = lines.filter { line ->
                val text = line.text.trim()
                val upper = text.uppercase(Locale("pt", "BR"))
                val box = line.boundingBox
                val onProductSide = box == null || box.centerX() < task.width * 0.68
                text.any { it.isLetter() } &&
                    line != priceLine &&
                    onProductSide &&
                    excludedWords.none { upper == it || upper.startsWith("$it ") } &&
                    !Regex("\\d{1,2}/\\d{1,2}/\\d{2,4}").containsMatchIn(text) &&
                    !Regex("(?i)R\\$").containsMatchIn(text)
            }.sortedBy { it.boundingBox?.top ?: Int.MAX_VALUE }
            val product = productLines.joinToString(" ") { it.text.trim() }
                .replace(Regex("\\s+"), " ")
                .take(100)
            onResult(product, price)
        }
        .addOnFailureListener { onResult("", null) }
        .addOnCompleteListener { recognizer.close() }
}

private class MarketDatabase(context: Context) : SQLiteOpenHelper(context, "market_prices.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE prices (id INTEGER PRIMARY KEY, product TEXT NOT NULL, price REAL NOT NULL, store TEXT NOT NULL, date TEXT NOT NULL, quantity INTEGER NOT NULL DEFAULT 1)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE prices ADD COLUMN quantity INTEGER NOT NULL DEFAULT 1")
    }

    fun loadAll(): List<PriceEntry> {
        val result = mutableListOf<PriceEntry>()
        readableDatabase.query("prices", arrayOf("id", "product", "price", "store", "date", "quantity"), null, null, null, null, "id DESC").use { cursor ->
            while (cursor.moveToNext()) {
                result.add(PriceEntry(cursor.getLong(0), cursor.getString(1), cursor.getDouble(2), cursor.getString(3), cursor.getString(4), cursor.getInt(5)))
            }
        }
        return result
    }

    fun replaceAll(entries: List<PriceEntry>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("prices", null, null)
            entries.forEach { entry ->
                val values = android.content.ContentValues().apply {
                    put("id", entry.id); put("product", entry.product); put("price", entry.price)
                    put("store", entry.store); put("date", entry.date); put("quantity", entry.quantity)
                }
                db.insertOrThrow("prices", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
