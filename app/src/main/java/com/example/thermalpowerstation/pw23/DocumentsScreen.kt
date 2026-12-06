package com.example.thermalpowerstation.pw23

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import com.example.thermalpowerstation.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val pdf = "application/pdf"
private const val docx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"

private data class EquipmentFile(val id: String, val name: String, val mime: String, val added: Long) {
    val kind get() = when (mime) { pdf -> "PDF"; docx -> "DOCX"; else -> "Фото" }
    val extension get() = when (mime) {
        pdf -> "pdf"
        docx -> "docx"
        else -> android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "img"
    }
}

private class EquipmentLibrary(private val context: Context) {
    private val directory = context.filesDir.resolve("equipment")
    private val preferences = context.getSharedPreferences("equipment", Context.MODE_PRIVATE)

    fun file(item: EquipmentFile) = directory.resolve("${item.id}.${item.extension}")

    fun read(): List<EquipmentFile> = preferences.all.mapNotNull { (id, raw) ->
        val data = JSONObject(raw as String)
        EquipmentFile(id, data.getString("name"), data.getString("mime"), data.getLong("added"))
            .takeIf { file(it).isFile }
    }

    fun rename(item: EquipmentFile) {
        val data = JSONObject().put("name", item.name).put("mime", item.mime).put("added", item.added)
        check(preferences.edit().putString(item.id, data.toString()).commit()) { "Не вдалося зберегти назву" }
    }

    /** Копія у внутрішньому сховищі доступна після завершення тимчасового дозволу GetContent. */
    fun add(uri: Uri): EquipmentFile {
        val resolver = context.contentResolver
        val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        } ?: "Файл обладнання"
        val type = resolver.getType(uri).orEmpty()
        val mime = when {
            type.startsWith("image/") -> type
            type == pdf || type == docx -> type
            name.endsWith(".pdf", true) -> pdf
            name.endsWith(".docx", true) -> docx
            else -> error("Підтримуються зображення, PDF і DOCX")
        }
        val item = EquipmentFile(UUID.randomUUID().toString(), name, mime, System.currentTimeMillis())
        directory.mkdirs()
        val destination = file(item)
        try {
            val input = resolver.openInputStream(uri) ?: error("Неможливо прочитати файл")
            input.use { source -> destination.outputStream().use { source.copyTo(it) } }
            rename(item)
        } catch (failure: Exception) {
            destination.delete()
            throw failure
        }
        return item
    }
}

@Composable
internal fun DocumentsScreen() {
    val context = LocalContext.current
    val library = remember(context) { EquipmentLibrary(context) }
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(emptyList<EquipmentFile>()) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var viewing by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(true) }

    LaunchedEffect(library) {
        try {
            items = withContext(Dispatchers.IO) { library.read() }
        } catch (failure: org.json.JSONException) {
            message = "Помилка читання каталогу"
        } finally {
            busy = false
        }
    }

    fun update(operation: () -> Unit) {
        busy = true
        message = ""
        scope.launch {
            try {
                items = withContext(Dispatchers.IO) {
                    operation()
                    library.read()
                }
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                message = failure.localizedMessage ?: "Не вдалося оновити каталог"
            } finally {
                busy = false
            }
        }
    }

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) update { library.add(uri) }
    }
    val document = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) update { library.add(uri) }
    }

    Panel("Матеріали обладнання") {
        Action("Додати фото", !busy) { photo.launch("image/*") }
        Action("Додати PDF", !busy) { document.launch(pdf) }
        Action("Додати DOCX", !busy) { document.launch(docx) }
        Choices(listOf("За датою ↓", "За типом"), sort) { sort = it }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotEmpty()) Text(message)
        if (items.isEmpty() && !busy) Text("Каталог порожній")
    }
    val ordered = items.sortedByDescending { it.added }.let { if (sort == 0) it else it.sortedBy { item -> item.kind } }
    ordered.forEach { item ->
        key(item.id) {
            Panel(item.name) {
                Text("${item.kind} · ${DateFormat.getDateTimeInstance().format(Date(item.added))}")
                val file = library.file(item)
                if (item.mime == docx) {
                    DocxPreview(file)
                } else Preview(file, item, 180, Modifier.fillMaxWidth().height(132.dp))
                Action("Відкрити ${item.kind}") {
                    if (item.kind == "Фото") viewing = item.id
                    else if (!openStationFile(context, library.file(item), item.mime)) {
                        message = "Для ${item.kind} потрібен системний переглядач"
                    }
                }
                TextButton(enabled = !busy, onClick = { editing = item.id; name = item.name }) {
                    Text("Перейменувати")
                }
            }
        }
    }
    items.firstOrNull { it.id == editing }?.let { item ->
        AlertDialog(onDismissRequest = { editing = null }, title = { Text("Назва файла") },
            text = { Field("Нова назва", name, { name = it }) },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                    val updated = item.copy(name = name.trim())
                    editing = null
                    update { library.rename(updated) }
                }) { Text("Зберегти") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Скасувати") } })
    }
    items.firstOrNull { it.id == viewing }?.let { item ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Surface(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleLarge)
                    Preview(library.file(item), item, 1440, Modifier.fillMaxWidth().weight(1f))
                    Action("Закрити фото") { viewing = null }
                }
            }
        }
    }
}

@Composable
private fun DocxPreview(file: File) {
    val excerpt by produceState<String?>(null, file) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                // Читаємо лише короткий фрагмент основного тексту без розпаковування всього DOCX.
                ZipFile(file).use { zip ->
                    val entry = zip.getEntry("word/document.xml")
                        ?.takeIf { it.size in 1..2_000_000 } ?: return@use ""
                    zip.getInputStream(entry).use { input ->
                        val parser = android.util.Xml.newPullParser()
                        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
                        parser.setInput(input, null)
                        val result = StringBuilder()
                        while (parser.next() != XmlPullParser.END_DOCUMENT && result.length < 220) {
                            if (parser.eventType == XmlPullParser.START_TAG && parser.name == "t") {
                                result.append(parser.nextText().take(220 - result.length))
                            }
                            if (parser.eventType == XmlPullParser.END_TAG && parser.name == "p") result.append(' ')
                        }
                        result.toString().trim()
                    }
                }
            }.getOrDefault("")
        }
    }
    Text(excerpt?.ifBlank { "Текстове прев’ю недоступне" } ?: "Завантаження прев’ю…",
        style = MaterialTheme.typography.bodyMedium, maxLines = 4,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
}

@Composable
private fun Preview(file: File, item: EquipmentFile, pixels: Int, modifier: Modifier) {
    val bitmap by produceState<Bitmap?>(null, file, pixels) {
        value = withContext(Dispatchers.IO) {
            // Під час декодування зменшуємо великі фото, а для PDF рендеримо першу сторінку.
            runCatching {
                if (item.mime == pdf) {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                        PdfRenderer(descriptor).use { renderer ->
                            if (renderer.pageCount == 0) null else renderer.openPage(0).use { page ->
                                val height = (pixels.toDouble() * page.height / page.width).toInt().coerceIn(1, pixels * 2)
                                Bitmap.createBitmap(pixels, height, Bitmap.Config.ARGB_8888).also {
                                    page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                }
                            }
                        }
                    }
                } else {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, options)
                    options.inSampleSize = 1
                    while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > pixels * 2) {
                        options.inSampleSize *= 2
                    }
                    options.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(file.path, options)
                }
            }.getOrNull()
        }
    }
    val image = bitmap
    if (image != null) Image(image.asImageBitmap(), item.name, modifier, contentScale = ContentScale.Fit)
    else Box(modifier, contentAlignment = Alignment.Center) { Text("Попередній перегляд") }
}
