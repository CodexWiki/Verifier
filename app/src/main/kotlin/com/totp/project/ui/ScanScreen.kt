package com.totp.project.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.totp.project.util.LegacyResults
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.totp.project.LockGuard
import com.totp.project.data.VaultStore
import com.totp.project.security.SettingsStore
import com.totp.project.otp.ImportParser
import com.totp.project.scan.QrAnalyzer
import com.totp.project.scan.QrImageDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(
    onBack: () -> Unit,
    onManualAdd: () -> Unit,
    onDone: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var torch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    var hasPermission by remember { mutableStateOf(hasCameraPermission()) }
    val activity = remember(context) { LegacyResults.findActivity(context) }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Permission is only ever requested from this screen, and the state follows the real
    // system result whenever we come back to the foreground.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasCameraPermission()
                if (granted != hasPermission) hasPermission = granted
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun handle(raw: String) {
        scope.launch {
            // 解析（Base32 / protobuf / 批量迁移）放到 Default 线程，主线程只做入库和提示
            val parsed = withContext(Dispatchers.Default) {
                runCatching { ImportParser.parseText(raw) }.getOrDefault(emptyList())
            }
            if (parsed.isEmpty()) {
                snackbar.showSnackbar(msg("这不是有效的 2FA 二维码"))
                return@launch
            }
            var added = 0
            parsed.forEach { if (VaultStore.indexOfDuplicate(it) == null) { VaultStore.add(it); added++ } }
            if (added == 0) {
                Toast.makeText(context, "这个账户已经在列表里了", Toast.LENGTH_SHORT).show()
                return@launch
            }
            Toast.makeText(context, "已添加 $added 个账户", Toast.LENGTH_SHORT).show()
            if (!SettingsStore.settings.value.scanContinuous) onDone()
        }
    }

    fun openGallery() {
        val host = activity ?: LegacyResults.findActivity(context) ?: return
        LegacyResults.pickImage(host) { uri ->
            if (uri != null) {
                LockGuard.suppress()
                // 相册图片动辄几千万像素：解码 + ZXing 识别以前直接跑在回调所在的主线程上，
                // 选完图整个界面冻住几秒，低端机还可能 ANR。现在整体进 IO。
                scope.launch {
                    val decoded = withContext(Dispatchers.IO) {
                        runCatching { QrImageDecoder.decodeUri(context, uri) }.getOrNull()
                    }
                    if (decoded == null) snackbar.showSnackbar(msg("图片中没有找到二维码"))
                    else handle(decoded)
                }
            }
        }
    }

    // Nothing is requested automatically on entry: the user decides when to grant camera access.

    // 系统返回键/手势也走 onBack：以前只有左上角的箭头能退出，误以为按钮没反应时只能杀进程
    BackHandler { onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("扫描二维码") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = msg("返回"))
                    }
                },
                actions = {
                    IconButton(onClick = { torch = !torch }) {
                        Icon(
                            if (torch) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                            contentDescription = msg("手电筒")
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(modifier = Modifier.padding(padding).fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.Black, RoundedCornerShape(24.dp))
            ) {
                if (hasPermission) {
                    CameraPreview(
                        onQr = { handle(it) },
                        onCameraReady = { camera = it },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp)
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(240.dp)
                            .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp))
                    )
                    Text(
                        "将二维码放入框内，会自动识别",
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 24.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("无法使用相机", color = Color.White)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "请授予相机权限，或从相册选择二维码图片、手动输入密钥。",
                            color = Color.White.copy(alpha = 0.7f),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Spacer(Modifier.height(12.dp))
                        androidx.compose.material3.Button(onClick = {
                            val host = activity ?: LegacyResults.findActivity(context)
                            if (host != null) {
                                ActivityCompat.requestPermissions(
                                    host,
                                    arrayOf(Manifest.permission.CAMERA),
                                    LegacyResults.RC_CAMERA_PERMISSION
                                )
                            }
                        }) {
                            Text("允许使用相机")
                        }
                        Spacer(Modifier.height(8.dp))
                        androidx.compose.material3.OutlinedButton(onClick = onManualAdd) {
                            Text("先手动输入密钥")
                        }
                        Spacer(Modifier.height(4.dp))
                        androidx.compose.material3.TextButton(onClick = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            runCatching { context.startActivity(intent) }
                        }) {
                            Text("打开系统设置授权", color = Color.White)
                        }
                        androidx.compose.material3.TextButton(onClick = onBack) {
                            Text("关闭", color = Color.White)
                        }
                    }
                }
            }

            LaunchedEffect(torch) {
                camera?.cameraControl?.enableTorch(torch)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = { openGallery() },
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.Image, contentDescription = null) },
                    text = { Text("相册导入") }
                )
                ExtendedFloatingActionButton(
                    onClick = onManualAdd,
                    modifier = Modifier.weight(1f),
                    icon = { Icon(Icons.Filled.Keyboard, contentDescription = null) },
                    text = { Text("手动输入") }
                )
            }
            androidx.compose.material3.TextButton(
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            ) {
                // 复用已有的「关闭」文案键，10 种语言都有译名
                Text("关闭")
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun CameraPreview(
    onQr: (String) -> Unit,
    onCameraReady: (Camera) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val handler = remember { Handler(Looper.getMainLooper()) }
    val currentOnQr by rememberUpdatedState(onQr)
    val currentOnReady by rememberUpdatedState(onCameraReady)
    val scanState = remember { ScanState() }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    LaunchedEffect(Unit) {
        try {
            val provider = awaitCameraProvider(context)
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor, QrAnalyzer { text ->
                val now = System.currentTimeMillis()
                if (text != scanState.last || now - scanState.at > 1500L) {
                    scanState.last = text
                    scanState.at = now
                    handler.post { currentOnQr(text) }
                }
            })
            provider.unbindAll()
            val camera = provider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis
            )
            handler.post { currentOnReady(camera) }
        } catch (e: Exception) {
            android.util.Log.w("Verifier", "camera bind failed", e)
        }
    }

    AndroidView(factory = { previewView }, modifier = modifier)
}

private class ScanState {
    var last: String = ""
    var at: Long = 0L
}

private suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider =
    suspendCancellableCoroutine { cont ->
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                try {
                    cont.resume(future.get())
                } catch (t: Throwable) {
                    cont.resumeWithException(t)
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }
