package app.lubemate.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import app.lubemate.data.Attachment
import app.lubemate.data.decodeScaled
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Uma fotografia na secção: já no servidor (`remote`) ou escolhida agora no telemóvel (`local`). */
private sealed interface PhotoItem {
    data class Remote(val a: Attachment) : PhotoItem
    data class Local(val uri: Uri) : PhotoItem
}

/**
 * Secção de fotografias e anexos de um registo.
 * `kept` são os anexos do servidor que se mantêm; `added` as fotos novas, enviadas ao guardar.
 */
@Composable
fun PhotoSection(
    kept: MutableList<Attachment>,
    added: MutableList<Uri>,
    thumbs: Map<String, Bitmap?>,
    onNeedImage: (String, Int) -> Unit,
) {
    val ctx = LocalContext.current
    val pickers = rememberPhotoPickers { added.addAll(it) }
    var viewing by remember { mutableStateOf<PhotoItem?>(null) }
    val items = kept.map { PhotoItem.Remote(it) } + added.map { PhotoItem.Local(it) }

    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Fotografias", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (items.isNotEmpty()) Text(plural(items.size, "anexo", "anexos"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (pickers != null) {
                item { AddTile(Icons.Outlined.PhotoCamera, "Câmara", pickers.first) }
                item { AddTile(Icons.Outlined.PhotoLibrary, "Galeria", pickers.second) }
            }
            items(items, key = { it.toString() }) { p ->
                Box(Modifier.size(88.dp)) {
                    when (p) {
                        is PhotoItem.Remote -> {
                            if (p.a.isImage) {
                                LaunchedEffect(p.a.location) { onNeedImage(p.a.location, 256) }
                                Thumb(thumbs["256:${p.a.location}"]) { viewing = p }
                            } else DocTile(p.a.name)
                        }
                        is PhotoItem.Local -> {
                            val bmp = rememberLocalBitmap(p.uri, 256)
                            Thumb(bmp, pending = true) { viewing = p }
                        }
                    }
                    // Remover
                    Box(
                        Modifier.align(Alignment.TopEnd).padding(4.dp).size(24.dp).clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable {
                                if (p is PhotoItem.Remote) kept.remove(p.a)
                                else { val u = (p as PhotoItem.Local).uri; added.remove(u); deleteAppPhoto(ctx, u) }
                            },
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Outlined.Close, "Remover", tint = Color.White, modifier = Modifier.size(16.dp)) }
                }
            }
        }
        if (added.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("As fotografias novas são enviadas para o servidor quando guardar.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    viewing?.let { p ->
        Dialog({ viewing = null }, DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewing = null }, contentAlignment = Alignment.Center) {
                val bmp = when (p) {
                    is PhotoItem.Remote -> {
                        LaunchedEffect(p.a.location) { onNeedImage(p.a.location, 1600) }
                        thumbs["1600:${p.a.location}"] ?: thumbs["256:${p.a.location}"]
                    }
                    is PhotoItem.Local -> rememberLocalBitmap(p.uri, 1600)
                }
                if (bmp != null) Image(bmp.asImageBitmap(), "Fotografia", contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize())
                else CircularProgressIndicator(color = Palette.Signal)
            }
        }
    }
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.size(88.dp).clip(RoundedCornerShape(14.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Thumb(bmp: Bitmap?, pending: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) Image(bmp.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        if (pending) Box(
            Modifier.align(Alignment.BottomStart).padding(4.dp).clip(RoundedCornerShape(50))
                .background(Palette.Signal).padding(horizontal = 6.dp, vertical = 1.dp),
        ) { Text("Nova", style = MaterialTheme.typography.labelSmall, color = Palette.Ink) }
    }
}

@Composable
private fun DocTile(name: String) {
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Outlined.Description, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center)
    }
}

@Composable
private fun rememberLocalBitmap(uri: Uri, maxDim: Int): Bitmap? {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, uri, maxDim) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                val b = decodeScaled(bytes, maxDim) ?: return@runCatching null
                val rot = androidx.exifinterface.media.ExifInterface(bytes.inputStream()).rotationDegrees
                if (rot == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height,
                    android.graphics.Matrix().apply { postRotate(rot.toFloat()) }, true)
            }.getOrNull()
        }
    }
    return bmp
}

/** Abre a câmara ou a galeria. Devolve null quando não há atividade (pré-visualizações e testes). */
@Composable
private fun rememberPhotoPickers(onPicked: (List<Uri>) -> Unit): Pair<() -> Unit, () -> Unit>? {
    if (LocalActivityResultRegistryOwner.current == null) return null
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        pendingCamera?.let { if (ok) onPicked(listOf(Uri.parse(it))) }
        pendingCamera = null
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        // Copia para a pasta da app: o acesso às fotos da galeria é temporário e o rascunho precisa delas mais tarde
        if (uris.isNotEmpty()) scope.launch {
            val copies = withContext(Dispatchers.IO) {
                uris.mapIndexedNotNull { i, u ->
                    runCatching {
                        val f = File(photoDir(ctx), "GAL_${System.currentTimeMillis()}_$i.jpg")
                        ctx.contentResolver.openInputStream(u)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
                        FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                    }.getOrNull()
                }
            }
            onPicked(copies)
        }
    }
    return {
        val file = File(photoDir(ctx), "IMG_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
        pendingCamera = uri.toString()
        camera.launch(uri)
    } to {
        gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }
}

private fun photoDir(ctx: android.content.Context) = File(ctx.filesDir, "photos").apply { mkdirs() }

/** Apaga uma fotografia que a própria app guardou (não toca em ficheiros de outras apps). */
fun deleteAppPhoto(ctx: android.content.Context, uri: Uri) {
    if (uri.authority == "${ctx.packageName}.files") uri.lastPathSegment?.let { File(photoDir(ctx), it).delete() }
}
