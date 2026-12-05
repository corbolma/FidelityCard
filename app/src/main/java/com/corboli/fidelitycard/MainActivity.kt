package com.corboli.fidelitycard

import android.app.Activity
import android.app.LocaleManager
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import java.util.Locale
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.MultiFormatWriter
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class Carta(val id: Long, val nome: String, val numero: String, val formato: String, val colore: Long)

val BLU = Color(0xFF1E88E5)
/** Sfondo chiaro ma tenue, meno abbagliante del bianco puro */
val SFONDO = Color(0xFFECEFF3)
const val URL_PROGETTO = "https://github.com/corbolma/FidelityCard"
val COLORI = listOf(0xFFE53935, 0xFF1E88E5, 0xFF43A047, 0xFFFB8C00, 0xFF8E24AA, 0xFF546E7A)
val FORMATI = listOf(
    "CODE_128", "EAN_13", "EAN_8", "UPC_A", "UPC_E", "CODE_39", "CODE_93",
    "ITF", "CODABAR", "QR_CODE", "DATA_MATRIX", "PDF_417", "AZTEC"
)

fun carteDaJson(arr: JSONArray): List<Carta> = (0 until arr.length()).map { i ->
    val o = arr.getJSONObject(i)
    Carta(o.getLong("id"), o.getString("nome"), o.getString("numero"), o.getString("formato"), o.getLong("colore"))
}

fun carteAJson(lista: List<Carta>): JSONArray {
    val arr = JSONArray()
    lista.forEach { c ->
        arr.put(JSONObject().put("id", c.id).put("nome", c.nome).put("numero", c.numero)
            .put("formato", c.formato).put("colore", c.colore))
    }
    return arr
}

class Archivio(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("carte", Context.MODE_PRIVATE)
    fun carica(): List<Carta> = carteDaJson(JSONArray(prefs.getString("lista", "[]")))
    fun salva(lista: List<Carta>) { prefs.edit().putString("lista", carteAJson(lista).toString()).apply() }
}

/** Scrive il file di backup (JSON leggibile). */
fun esportaBackup(ctx: Context, uri: Uri, carte: List<Carta>): Boolean = try {
    val json = JSONObject().put("app", "FidelityCard").put("versione", 1).put("carte", carteAJson(carte))
    ctx.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(json.toString(2).toByteArray()) }
    true
} catch (e: Exception) { false }

/** Legge un file di backup. Restituisce null se il file non è valido. */
fun leggiBackup(ctx: Context, uri: Uri): List<Carta>? = try {
    val txt = ctx.contentResolver.openInputStream(uri)!!.use { it.bufferedReader().readText() }.trim()
    carteDaJson(if (txt.startsWith("[")) JSONArray(txt) else JSONObject(txt).getJSONArray("carte"))
} catch (e: Exception) { null }

fun creaBarcode(testo: String, formato: String, w: Int, h: Int): Bitmap? = try {
    val f = BarcodeFormat.valueOf(formato)
    val quadrato = f == BarcodeFormat.QR_CODE || f == BarcodeFormat.AZTEC || f == BarcodeFormat.DATA_MATRIX
    val m = MultiFormatWriter().encode(testo, f, w, if (quadrato) w else h)
    val px = IntArray(m.width * m.height)
    for (y in 0 until m.height) for (x in 0 until m.width)
        px[y * m.width + x] = if (m.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    Bitmap.createBitmap(px, m.width, m.height, Bitmap.Config.ARGB_8888)
} catch (e: Exception) { null }

/** Legge un codice a barre da un'immagine (galleria, condivisione, drag & drop). Restituisce numero e formato. */
fun leggiCodiceDaImmagine(ctx: Context, uri: Uri): Pair<String, String>? = try {
    val dim = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, dim) }
    var scala = 1
    while (maxOf(dim.outWidth, dim.outHeight) / scala > 2000) scala *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = scala })
    }
    if (bmp == null) null else {
        val ruotata = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(90f) }, true)
        val hints = mapOf(DecodeHintType.TRY_HARDER to true)
        val reader = MultiFormatReader()
        var trovato: Pair<String, String>? = null
        loop@ for (b in listOf(bmp, ruotata)) {
            val px = IntArray(b.width * b.height)
            b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            val src = RGBLuminanceSource(b.width, b.height, px)
            for (bin in listOf(HybridBinarizer(src), GlobalHistogramBinarizer(src))) {
                try {
                    val r = reader.decode(BinaryBitmap(bin), hints)
                    trovato = r.text to r.barcodeFormat.name
                    break@loop
                } catch (e: Exception) { reader.reset() }
            }
        }
        trovato
    }
} catch (e: Exception) { null }

/** Ultima release pubblicata su GitHub. */
data class Aggiornamento(val versione: String, val apk: String?, val pagina: String)

/** Legge l'ultima release dal repository (come le app Corbol). Lancia un'eccezione se non riesce. */
fun ultimaRelease(versioneApp: String): Aggiornamento {
    val api = URL_PROGETTO.replace("https://github.com/", "https://api.github.com/repos/") + "/releases/latest"
    val conn = URL(api).openConnection() as HttpURLConnection
    try {
        conn.connectTimeout = 10000; conn.readTimeout = 10000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "FidelityCard/$versioneApp")
        val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        val tag = o.getString("tag_name").removePrefix("v")
        val assets = o.optJSONArray("assets") ?: JSONArray()
        // si propone solo un APK pubblicato nelle release di questo repository
        val apk = (0 until assets.length()).map { assets.getJSONObject(it).optString("browser_download_url") }
            .firstOrNull { it.startsWith("$URL_PROGETTO/releases/download/") && it.endsWith(".apk") }
        return Aggiornamento(tag, apk, "$URL_PROGETTO/releases/tag/v$tag")
    } finally { conn.disconnect() }
}

/** true se la versione a è più recente di b (es. "2.10" > "2.9"). */
fun piuRecente(a: String, b: String): Boolean {
    val x = a.split('.').map { it.toIntOrNull() ?: 0 }
    val y = b.split('.').map { it.toIntOrNull() ?: 0 }
    for (i in 0 until maxOf(x.size, y.size)) {
        val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }
        if (d != 0) return d > 0
    }
    return false
}

fun versioneApp(ctx: Context): String =
    try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { null } ?: "?"

private fun linguaSalvata(ctx: Context): String =
    ctx.getSharedPreferences("impostazioni", Context.MODE_PRIVATE).getString("lingua", "") ?: ""

class MainActivity : ComponentActivity() {
    private val condivisa = mutableStateOf<Uri?>(null)

    // Fino ad Android 12 la lingua scelta nell'app si applica qui; da Android 13 ci pensa il sistema (LocaleManager)
    override fun attachBaseContext(base: Context) {
        val l = if (Build.VERSION.SDK_INT < 33) linguaSalvata(base) else ""
        super.attachBaseContext(
            if (l.isEmpty()) base
            else base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(Locale.forLanguageTag(l)) })
        )
    }

    /** "" = lingua del telefono, altrimenti "it" / "en" */
    private fun linguaCorrente(): String =
        if (Build.VERSION.SDK_INT >= 33) {
            val ll = getSystemService(LocaleManager::class.java).applicationLocales
            if (ll.isEmpty) "" else ll[0].language
        } else linguaSalvata(this)

    private fun impostaLingua(l: String) {
        if (Build.VERSION.SDK_INT >= 33) {
            getSystemService(LocaleManager::class.java).applicationLocales =
                if (l.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(l)
        } else {
            getSharedPreferences("impostazioni", Context.MODE_PRIVATE).edit().putString("lingua", l).commit()
            recreate()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val archivio = Archivio(this)
        if (savedInstanceState == null) leggiIntent(intent)
        val lingua = linguaCorrente()
        setContent {
            LaunchedEffect(Unit) { luminosita(false) }
            MaterialTheme {
                App(archivio, condivisa.value, onCondivisaGestita = { condivisa.value = null },
                    lingua = lingua, onLingua = { impostaLingua(it) }) { max -> luminosita(max) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leggiIntent(intent)
    }

    @Suppress("DEPRECATION")
    private fun leggiIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true)
            condivisa.value = i.getParcelableExtra(Intent.EXTRA_STREAM)
    }

    private fun luminosita(max: Boolean) {
        // icone della barra di stato: bianche sopra l'header blu, scure sulla schermata bianca della carta
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = max
        window.attributes = window.attributes.apply {
            screenBrightness = if (max) 1f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun App(
    archivio: Archivio, condivisa: Uri?, onCondivisaGestita: () -> Unit,
    lingua: String, onLingua: (String) -> Unit, luminosita: (Boolean) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var carte by remember { mutableStateOf(archivio.carica()) }
    // si salva solo l'id, così la carta aperta sopravvive a una ricreazione dell'activity
    var apertaId by rememberSaveable { mutableStateOf<Long?>(null) }
    // Carta in modifica: id 0 = nuova carta
    var editor by remember { mutableStateOf<Carta?>(null) }
    var trascinando by remember { mutableStateOf(false) }
    fun aggiorna(n: List<Carta>) { carte = n; archivio.salva(n) }
    fun nuova(numero: String, formato: String) { editor = Carta(0, "", numero, formato, COLORI.first()) }

    fun daImmagine(uri: Uri) {
        scope.launch {
            val r = withContext(Dispatchers.Default) { leggiCodiceDaImmagine(ctx, uri) }
            if (r != null) nuova(r.first, r.second)
            else Toast.makeText(ctx, ctx.getString(R.string.no_code_found), Toast.LENGTH_LONG).show()
        }
    }

    val scanner = rememberLauncherForActivityResult(ScanContract()) { r ->
        if (r.contents != null) nuova(r.contents, r.formatName ?: "CODE_128")
    }
    val galleria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) daImmagine(uri)
    }

    fun avviso(testo: String) = Toast.makeText(ctx, testo, Toast.LENGTH_LONG).show()

    // Controllo aggiornamenti: automatico al massimo una volta al giorno (disattivabile), o a richiesta dal menu
    val impostazioni = remember { ctx.getSharedPreferences("impostazioni", Context.MODE_PRIVATE) }
    var autoAggiorna by remember { mutableStateOf(impostazioni.getBoolean("autoAggiorna", true)) }
    var aggiornamento by remember { mutableStateOf<Aggiornamento?>(null) }
    var mostraAggiornamento by remember { mutableStateOf(false) }
    val versione = remember { versioneApp(ctx) }
    fun controllaAggiornamenti(manuale: Boolean) {
        impostazioni.edit().putLong("ultimoControllo", System.currentTimeMillis()).apply()
        scope.launch {
            val r = withContext(Dispatchers.IO) { try { ultimaRelease(versione) } catch (e: Exception) { null } }
            when {
                r == null -> if (manuale) avviso(ctx.getString(R.string.update_error))
                piuRecente(r.versione, versione) -> { aggiornamento = r; if (manuale) mostraAggiornamento = true }
                manuale -> avviso(ctx.getString(R.string.update_none, versione))
            }
        }
    }
    LaunchedEffect(Unit) {
        if (autoAggiorna && System.currentTimeMillis() - impostazioni.getLong("ultimoControllo", 0) > 24 * 3600 * 1000L)
            controllaAggiornamenti(false)
    }
    aggiornamento?.let { a -> if (mostraAggiornamento) DialogoAggiornamento(a, versione) { mostraAggiornamento = false } }
    val esporta = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            if (esportaBackup(ctx, uri, carte)) avviso(ctx.getString(R.string.backup_saved, carte.size))
            else avviso(ctx.getString(R.string.backup_error))
        }
    }
    val importa = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val lette = leggiBackup(ctx, uri)
            if (lette == null) avviso(ctx.getString(R.string.backup_error))
            else {
                // aggiunge solo le carte che non ci sono già (stesso id o stesso numero+formato)
                val nuove = lette.filter { n -> carte.none { it.id == n.id || (it.numero == n.numero && it.formato == n.formato) } }
                aggiorna(carte + nuove)
                avviso(ctx.getString(R.string.backup_imported, nuove.size, lette.size - nuove.size))
            }
        }
    }

    LaunchedEffect(condivisa) {
        if (condivisa != null) { apertaId = null; daImmagine(condivisa); onCondivisaGestita() }
    }

    val bersaglio = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { trascinando = true }
            override fun onExited(event: DragAndDropEvent) { trascinando = false }
            override fun onEnded(event: DragAndDropEvent) { trascinando = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                trascinando = false
                val de = event.toAndroidDragEvent()
                (ctx as? Activity)?.requestDragAndDropPermissions(de)
                val uri = de.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri ?: return false
                daImmagine(uri)
                return true
            }
        }
    }

    editor?.let { e ->
        EditorCarta(e, onAnnulla = { editor = null }) { salvata ->
            if (salvata.id == 0L) aggiorna(carte + salvata.copy(id = System.currentTimeMillis()))
            else aggiorna(carte.map { if (it.id == salvata.id) salvata else it })
            editor = null
        }
    }

    val c = carte.find { it.id == apertaId }
    if (c != null) {
        DisposableEffect(c.id) { luminosita(true); onDispose { luminosita(false) } }
        // la carta si chiude solo con la X o con "Chiudi": il gesto indietro viene ignorato
        BackHandler { }
        Dettaglio(c, onChiudi = { apertaId = null }, onModifica = { editor = c },
            onElimina = { aggiorna(carte.filter { it.id != c.id }); apertaId = null })
        return
    }

    Scaffold(
        containerColor = SFONDO,
        modifier = Modifier.dragAndDropTarget(
            shouldStartDragAndDrop = { ev -> ev.mimeTypes().any { it.startsWith("image/") } },
            target = bersaglio
        ),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
                actions = {
                    SelettoreLingua(lingua, onLingua)
                    MenuBackup(
                        onEsporta = { esporta.launch("FidelityCard-backup-${java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())}.json") },
                        onImporta = { importa.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                        onControlla = { controllaAggiornamenti(true) },
                        autoAggiorna = autoAggiorna,
                        onAutoAggiorna = { autoAggiorna = it; impostazioni.edit().putBoolean("autoAggiorna", it).apply() }
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BLU, titleContentColor = Color.White)
            )
        },
        floatingActionButton = {
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SmallFloatingActionButton(onClick = { nuova("", "CODE_128") }) { Text("+", fontSize = 22.sp) }
                SmallFloatingActionButton(onClick = {
                    galleria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text(stringResource(R.string.from_image), modifier = Modifier.padding(horizontal = 12.dp)) }
                ExtendedFloatingActionButton(onClick = {
                    scanner.launch(ScanOptions().setPrompt(ctx.getString(R.string.scan_prompt)).setBeepEnabled(false))
                }) { Text(stringResource(R.string.scan)) }
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
        aggiornamento?.let { a ->
            Text(stringResource(R.string.update_banner, a.versione), color = Color.White, fontWeight = FontWeight.Medium,
                modifier = Modifier.fillMaxWidth().background(Color(0xFF43A047)).clickable { mostraAggiornamento = true }
                    .padding(horizontal = 16.dp, vertical = 12.dp))
        }
        Box(Modifier.fillMaxSize()) {
            if (carte.isEmpty()) {
                Text(
                    stringResource(R.string.no_cards),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 40.dp).padding(bottom = 120.dp)
                )
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 16.dp, 16.dp, 200.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(carte, key = { it.id }) { carta ->
                        Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(16.dp))
                            .background(Color(carta.colore)).clickable { apertaId = carta.id }.padding(20.dp)) {
                            Text(carta.nome, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Text(carta.numero, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.align(Alignment.BottomStart))
                        }
                    }
                }
            }
            if (trascinando) {
                Box(Modifier.fillMaxSize().padding(16.dp).clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f))
                    .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.drop_here), fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        }
    }
}

@Composable
fun SelettoreLingua(lingua: String, onLingua: (String) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val sistema = stringResource(R.string.system_language)
    Box {
        TextButton(onClick = { menu = true }) {
            Text("🌐 " + (if (lingua.isEmpty()) "Auto" else lingua.uppercase()), color = Color.White, fontSize = 16.sp)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            listOf("" to sistema, "it" to "Italiano", "en" to "English").forEach { (codice, nome) ->
                DropdownMenuItem(
                    text = { Text((if (codice == lingua) "✓  " else "     ") + nome) },
                    onClick = { menu = false; if (codice != lingua) onLingua(codice) }
                )
            }
        }
    }
}

@Composable
fun MenuBackup(
    onEsporta: () -> Unit, onImporta: () -> Unit,
    onControlla: () -> Unit, autoAggiorna: Boolean, onAutoAggiorna: (Boolean) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    if (info) Informazioni { info = false }
    Box {
        TextButton(onClick = { menu = true }) { Text("⋮", color = Color.White, fontSize = 22.sp) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(stringResource(R.string.backup_export)) }, onClick = { menu = false; onEsporta() })
            DropdownMenuItem(text = { Text(stringResource(R.string.backup_import)) }, onClick = { menu = false; onImporta() })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.update_check)) }, onClick = { menu = false; onControlla() })
            DropdownMenuItem(text = { Text((if (autoAggiorna) "✓  " else "     ") + stringResource(R.string.update_auto)) },
                onClick = { onAutoAggiorna(!autoAggiorna) })
            HorizontalDivider()
            DropdownMenuItem(text = { Text(stringResource(R.string.about)) }, onClick = { menu = false; info = true })
        }
    }
}

/** Finestra "Informazioni": versione, autore, licenza e link al progetto. */
@Composable
fun Informazioni(onChiudi: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val versione = remember { versioneApp(ctx) }
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(stringResource(R.string.app_name), fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.about_description))
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.about_version, versione))
                Text(stringResource(R.string.about_author, "Mauro Corboli"))
                Text(stringResource(R.string.about_license))
                Text(URL_PROGETTO.removePrefix("https://"), color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { uri.openUri(URL_PROGETTO) })
            }
        },
        confirmButton = { TextButton(onClick = onChiudi) { Text(stringResource(R.string.close)) } }
    )
}

/** Propone di scaricare la nuova versione: il download parte nel browser, poi si apre l'APK per installarlo. */
@Composable
fun DialogoAggiornamento(a: Aggiornamento, installata: String, onChiudi: () -> Unit) {
    val uri = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onChiudi,
        title = { Text(stringResource(R.string.update_title)) },
        text = { Text(stringResource(R.string.update_text, a.versione, installata)) },
        confirmButton = { TextButton(onClick = { onChiudi(); uri.openUri(a.apk ?: a.pagina) }) { Text(stringResource(R.string.update_download)) } },
        dismissButton = {
            Row {
                TextButton(onClick = { uri.openUri(a.pagina) }) { Text(stringResource(R.string.update_news)) }
                TextButton(onClick = onChiudi) { Text(stringResource(R.string.update_later)) }
            }
        }
    )
}

@Composable
fun EditorCarta(iniziale: Carta, onAnnulla: () -> Unit, onSalva: (Carta) -> Unit) {
    var nome by remember { mutableStateOf(iniziale.nome) }
    var numero by remember { mutableStateOf(iniziale.numero) }
    var formato by remember { mutableStateOf(iniziale.formato) }
    var colore by remember { mutableStateOf(iniziale.colore) }
    var menu by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onAnnulla,
        title = { Text(stringResource(if (iniziale.id == 0L) R.string.new_card else R.string.edit_card)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nome, { nome = it }, label = { Text(stringResource(R.string.store_hint)) }, singleLine = true)
                OutlinedTextField(numero, { numero = it }, label = { Text(stringResource(R.string.card_number)) }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { menu = true }) {
                        Text(stringResource(R.string.code_type) + ": " + formato)
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        (if (formato in FORMATI) FORMATI else listOf(formato) + FORMATI).forEach { f ->
                            DropdownMenuItem(text = { Text(f) }, onClick = { formato = f; menu = false })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORI.forEach { k ->
                        Box(Modifier.size(32.dp).clip(CircleShape).background(Color(k)).clickable { colore = k }
                            .then(if (k == colore) Modifier.border(3.dp, Color.Black, CircleShape) else Modifier))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSalva(iniziale.copy(nome = nome.trim(), numero = numero.trim(), formato = formato, colore = colore)) },
                enabled = nome.isNotBlank() && numero.isNotBlank()) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onAnnulla) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
fun Dettaglio(c: Carta, onChiudi: () -> Unit, onModifica: () -> Unit, onElimina: () -> Unit) {
    var conferma by remember { mutableStateOf(false) }
    val bmp = remember(c.numero, c.formato) { creaBarcode(c.numero, c.formato, 900, 300) }
    Box(Modifier.fillMaxSize().background(SFONDO).systemBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(c.nome, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.Black, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            // il codice resta su un riquadro bianco: serve il contrasto pieno per la lettura alla cassa
            if (bmp != null) Image(bmp.asImageBitmap(), contentDescription = c.numero,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White).padding(16.dp))
            else Text(stringResource(R.string.invalid_number, c.formato), color = Color.Red, textAlign = TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Text(c.numero, fontSize = 22.sp, letterSpacing = 2.sp, color = Color.Black)
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onChiudi) { Text(stringResource(R.string.close)) }
                OutlinedButton(onClick = onModifica) { Text(stringResource(R.string.edit)) }
                OutlinedButton(onClick = { conferma = true }) { Text(stringResource(R.string.delete)) }
            }
        }
        IconButton(onClick = onChiudi, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Text("✕", fontSize = 26.sp, color = Color.Black)
        }
    }
    if (conferma) AlertDialog(
        onDismissRequest = { conferma = false },
        title = { Text(stringResource(R.string.delete_confirm, c.nome)) },
        confirmButton = { TextButton(onClick = onElimina) { Text(stringResource(R.string.delete)) } },
        dismissButton = { TextButton(onClick = { conferma = false }) { Text(stringResource(R.string.cancel)) } }
    )
}
