package app.waraq.reader.feature_tables.camera_table_scanner

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.waraq.reader.R
import app.waraq.reader.feature_tables.ocr.OcrBusyOverlay
import app.waraq.reader.feature_tables.ocr.OcrLanguage
import app.waraq.reader.feature_tables.ocr.OcrPackCard
import app.waraq.reader.feature_tables.ocr.OcrPackState
import app.waraq.reader.feature_tables.ocr.TableCropOverlay
import app.waraq.reader.feature_tables.ocr.TableOcrEngine
import app.waraq.reader.feature_tables.ocr.TableReviewScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors

/**
 * Offline Arabic table scanner (v3):
 * 1) optional one-time ara_fast/eng_fast pack download (then offline),
 * 2) CameraX capture, 3) draggable crop corners, 4) grayscale+contrast,
 *    projection-profile cell splitting, Tesseract per cell,
 * 5) editable review grid before copy/export.
 * No Arabic table is ever fed to a Latin-only engine again.
 */
@Composable
fun CameraTableScannerScreen(
    onTableScanned: (List<List<String>>) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val engine = remember(context) { TableOcrEngine(context) }
    var language by remember { mutableStateOf(OcrLanguage.ARABIC) }
    var packState by remember(language) { mutableStateOf(engine.packState(language)) }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var croppedPhoto by remember { mutableStateOf<Bitmap?>(null) }
    var reviewRows by remember { mutableStateOf<List<List<String>>?>(null) }
    var recognizing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val imageCapture = remember { ImageCapture.Builder().build() }

    fun downloadPack() {
        packState = OcrPackState.Downloading(0f)
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                engine.downloadPacks(language) { fraction ->
                    scope.launch { packState = OcrPackState.Downloading(fraction) }
                }
            }
            packState = if (ok) {
                OcrPackState.Ready
            } else {
                OcrPackState.Failed("download")
            }
        }
    }

    val currentReview = reviewRows
    if (currentReview != null) {
        TableReviewScreen(
            initialRows = currentReview,
            previewPhoto = croppedPhoto,
            onConfirm = { rows -> onTableScanned(rows) },
            onCancel = {
                reviewRows = null
                photo = null
                croppedPhoto = null
            },
            modifier = modifier
        )
        return
    }

    val currentPhoto = photo
    if (currentPhoto != null) {
        Box(modifier = modifier.fillMaxSize()) {
            TableCropOverlay(
                photo = currentPhoto,
                onConfirm = { left, top, right, bottom ->
                    val cropped = cropBitmap(currentPhoto, left, top, right, bottom)
                    croppedPhoto = cropped
                    recognizing = true
                    failed = false
                    scope.launch {
                        val rows = withContext(Dispatchers.IO) {
                            runCatching {
                                engine.recognizeTable(cropped, language)
                            }.getOrDefault(emptyList())
                        }
                        recognizing = false
                        if (rows.isEmpty()) {
                            failed = true
                            photo = null
                        } else {
                            reviewRows = rows
                        }
                    }
                },
                onCancel = { photo = null }
            )
            if (recognizing) OcrBusyOverlay()
        }
        return
    }

    Box(modifier = modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission && packState == OcrPackState.Ready) {
            CameraPreview(imageCapture = imageCapture)
        }

        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(20.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (packState != OcrPackState.Ready) {
                OcrPackCard(
                    state = packState,
                    language = language,
                    onLanguageChange = {
                        language = it
                        packState = engine.packState(it)
                    },
                    onDownload = { downloadPack() }
                )
            }
            if (!hasPermission) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(22.dp)) {
                        Text(
                            text = stringResource(R.string.camera_permission_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.camera_permission_body),
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(Modifier.size(16.dp))
                        Button(
                            onClick = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        ) {
                            Text(stringResource(R.string.grant_camera))
                        }
                    }
                }
            }
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(16.dp)
                .background(Color.Black.copy(alpha = 0.45f), CircleShape)
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.back),
                tint = Color.White
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (failed) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = stringResource(R.string.scan_failed),
                        modifier = Modifier.padding(14.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (hasPermission && packState == OcrPackState.Ready && !recognizing) {
                Button(
                    onClick = {
                        failed = false
                        capturePhoto(
                            context = context,
                            imageCapture = imageCapture,
                            onPhoto = { bitmap -> photo = bitmap },
                            onFailure = { failed = true }
                        )
                    },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_camera),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.capture))
                }
            }
        }
        if (recognizing) OcrBusyOverlay()
    }
}

@Composable
private fun CameraPreview(imageCapture: ImageCapture) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }

    DisposableEffect(lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    imageCapture
                )
            }
        }, executor)
        onDispose {
            runCatching { providerFuture.get().unbindAll() }
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

private fun capturePhoto(
    context: Context,
    imageCapture: ImageCapture,
    onPhoto: (Bitmap) -> Unit,
    onFailure: () -> Unit
) {
    val photoFile = File(context.cacheDir, "waraq-table-scan.jpg")
    val options = ImageCapture.OutputFileOptions.Builder(photoFile).build()
    imageCapture.takePicture(
        options,
        Executors.newSingleThreadExecutor(),
        object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                val bitmap = decodeUpright(photoFile)
                if (bitmap == null) {
                    ContextCompat.getMainExecutor(context).execute { onFailure() }
                } else {
                    ContextCompat.getMainExecutor(context).execute { onPhoto(bitmap) }
                }
            }

            override fun onError(exception: ImageCaptureException) {
                ContextCompat.getMainExecutor(context).execute { onFailure() }
            }
        }
    )
}

/** Decodes the capture upright (EXIF rotation) at a bounded size. */
private fun decodeUpright(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    val decoded = BitmapFactory.decodeFile(file.absolutePath, options) ?: return null
    val orientation = runCatching {
        ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL
        )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
    val degrees = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
        else -> 0f
    }
    if (degrees == 0f) return decoded
    val matrix = Matrix().apply { postRotate(degrees) }
    return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
}

private fun cropBitmap(
    photo: Bitmap,
    leftFraction: Float,
    topFraction: Float,
    rightFraction: Float,
    bottomFraction: Float
): Bitmap {
    val left = (leftFraction * photo.width).toInt().coerceIn(0, photo.width - 1)
    val top = (topFraction * photo.height).toInt().coerceIn(0, photo.height - 1)
    val width = ((rightFraction - leftFraction) * photo.width).toInt()
        .coerceIn(1, photo.width - left)
    val height = ((bottomFraction - topFraction) * photo.height).toInt()
        .coerceIn(1, photo.height - top)
    return Bitmap.createBitmap(photo, left, top, width, height)
}
