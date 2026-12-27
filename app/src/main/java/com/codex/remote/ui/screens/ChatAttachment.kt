package com.codex.remote.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.codex.remote.data.rpc.AttachmentFailure
import com.codex.remote.domain.RemoteAttachment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal val LocalAttachmentReader = staticCompositionLocalOf<suspend (RemoteAttachment) -> ByteArray> {
    { error("请先连接电脑") }
}

private class LoadedFile(val bytes: ByteArray, val name: String, val mime: String, val bitmap: Bitmap)

// Only decode a bounded preview. Saving writes the exact original bytes, including metadata.
private fun prepareFile(file: RemoteAttachment, bytes: ByteArray): LoadedFile {
    val name = file.path.substringAfterLast('/').substringAfterLast('\\')
        .filterNot { it.isISOControl() || it in '\u202a'..'\u202e' || it in '\u2066'..'\u2069' }.takeLast(120)
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val mime = options.outMimeType ?: error("图片格式无法识别")
    val width = options.outWidth
    val height = options.outHeight
    check(width in 1..32768 && height in 1..32768 && width.toLong() * height <= 100_000_000L) {
        "图片尺寸过大，无法在手机预览"
    }
    options.inJustDecodeBounds = false
    while (maxOf(width, height) / options.inSampleSize.coerceAtLeast(1) > 1600) {
        options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
    }
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: error("图片无法解码")
    val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "png"
    val safeName = name.substringBeforeLast('.').ifBlank { "codex-image" } + "." + ext
    return LoadedFile(bytes, safeName, mime, bitmap)
}

@Composable
internal fun ChatAttachment(
    file: RemoteAttachment,
    itemId: String,
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    val read = LocalAttachmentReader.current
    key(itemId, file, read) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val colors = MaterialTheme.colorScheme
        var loaded by remember { mutableStateOf<LoadedFile?>(null) }
        var error by remember { mutableStateOf<String?>(null) }
        var expanded by remember { mutableStateOf(false) }
        var saving by remember { mutableStateOf(false) }
        var attempt by remember { mutableIntStateOf(1) }
        val busy = loaded == null && error == null
        LaunchedEffect(attempt) {
            error = null
            try {
                val bytes = read(file)
                loaded = withContext(Dispatchers.Default) { prepareFile(file, bytes) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (e: Exception) {
                error = when (e) {
                    is AttachmentFailure -> e.message ?: "无法读取远程文件"
                    is IllegalStateException -> "无法预览，请确认连接、对话和图片格式后重试"
                    else -> "暂时无法读取，请检查连接和文件权限"
                }
            }
        }
        val result = loaded
        val bitmap = result?.bitmap
        val launchSave = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument(result?.mime ?: "application/octet-stream"),
        ) { target ->
            if (target != null && result != null && !saving) scope.launch {
                saving = true
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(target, "wt")).use {
                            it.write(result.bytes)
                        }
                    }
                    Toast.makeText(context, "已保存到所选位置", Toast.LENGTH_SHORT).show()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    Toast.makeText(context, "保存失败，请更换位置重试", Toast.LENGTH_SHORT).show()
                } finally { saving = false }
            }
        }
        val save = { if (result != null && !saving) {
            try { launchSave.launch(result.name) }
            catch (_: android.content.ActivityNotFoundException) {
                Toast.makeText(context, "未找到系统文件选择器", Toast.LENGTH_SHORT).show()
            }
        } }
        val title = label ?: if (file.generated) "生成的图片" else "已查看 1 张图像"
        Surface(
            modifier = modifier.padding(vertical = 6.dp).testTag("attachment-$itemId"),
            shape = RoundedCornerShape(18.dp),
            color = colors.onSurface.copy(alpha = .045f),
        ) {
            Column {
                if (bitmap != null && file.generated) {
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val ratio = bitmap.width.toFloat() / bitmap.height
                        val height = (maxWidth / ratio).coerceIn(48.dp, 400.dp)
                        Image(bitmap.asImageBitmap(), "查看大图", Modifier.width(minOf(maxWidth, height * ratio))
                            .height(height).align(Alignment.Center)
                            .clip(RoundedCornerShape(18.dp)).clickable { expanded = true }, contentScale = ContentScale.Fit)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp)
                    .heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (bitmap != null && !file.generated) {
                        Image(bitmap.asImageBitmap(), "查看大图",
                            Modifier.padding(vertical = 5.dp).widthIn(max = 104.dp).heightIn(max = 110.dp)
                                .aspectRatio((bitmap.width.toFloat() / bitmap.height).coerceIn(.35f, 3f))
                                .clip(RoundedCornerShape(9.dp)).clickable { expanded = true },
                            contentScale = ContentScale.Fit)
                    } else if (busy) CircularProgressIndicator(Modifier.size(19.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Outlined.Image, null,
                        Modifier.size(19.dp), tint = colors.onSurfaceVariant)
                    Spacer(Modifier.width(9.dp))
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(when {
                            error != null -> error.orEmpty()
                            busy -> "正在从电脑读取…"
                            result != null -> android.text.format.Formatter.formatShortFileSize(context, result.bytes.size.toLong())
                            else -> ""
                        }, style = MaterialTheme.typography.bodySmall,
                            color = if (error == null) colors.onSurfaceVariant else colors.error)
                    }
                    if (result != null) {
                        TextButton(enabled = !saving, onClick = save) {
                            Text(if (saving) "保存中" else "保存原图")
                        }
                    } else if (!busy) {
                        TextButton(onClick = { attempt++ }) { Text("重试") }
                    }
                }
            }
        }
        if (expanded && bitmap != null) {
            Dialog(onDismissRequest = { expanded = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
                var scale by remember { mutableFloatStateOf(1f) }
                var x by remember { mutableFloatStateOf(0f) }
                var y by remember { mutableFloatStateOf(0f) }
                Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                    Image(bitmap.asImageBitmap(), title, Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 5f)
                                val mx = size.width * (scale - 1) / 2
                                val my = size.height * (scale - 1) / 2
                                x = (x + pan.x).coerceIn(-mx, mx)
                                y = (y + pan.y).coerceIn(-my, my)
                            }
                        }.graphicsLayer { scaleX = scale; scaleY = scale; translationX = x; translationY = y },
                        contentScale = ContentScale.Fit)
                    Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().background(Color.Black.copy(.55f))
                        .statusBarsPadding().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { expanded = false }) {
                            Icon(Icons.Outlined.Close, "关闭预览", tint = Color.White)
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(enabled = !saving, onClick = save) { Text("保存原图", color = Color.White) }
                    }
                }
            }
        }
    }
}
