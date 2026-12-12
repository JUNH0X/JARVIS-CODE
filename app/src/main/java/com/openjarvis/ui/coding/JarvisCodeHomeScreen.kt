
package com.openjarvis.ui.coding

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalContext
import com.openjarvis.local.Gemma4LocalChatController
import com.openjarvis.local.GEMMA4_E4B_SIZE_BYTES
import com.openjarvis.local.GemmaBackendPreference
import com.openjarvis.local.GemmaChatMessage
import com.openjarvis.local.GemmaChatUiState
import com.openjarvis.local.GemmaModelStatus
import java.util.Locale

private val JBackground = Color(0xFF050B14)
private val JSurface = Color(0xFF0D1928)
private val JSurface2 = Color(0xFF122438)
private val JCyan = Color(0xFF45DFFF)
private val JBlue = Color(0xFF258BFF)
private val JText = Color(0xFFE8F7FF)
private val JMuted = Color(0xFF8299AD)
private val JBorder = Color(0xFF1B4058)

private enum class JarvisTab(
    val title: String,
    val icon: ImageVector
) {
    ASSISTANT("JARVIS", Icons.Default.AutoAwesome),
    WORKSPACE("CODE", Icons.Default.Code),
    PROJECTS("PROJECTS", Icons.Default.Folder),
    SETTINGS("SETTINGS", Icons.Default.Settings)
}

@Composable
fun JarvisCodeHomeScreen(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current.applicationContext
    val chatController = remember(context) { Gemma4LocalChatController(context) }
    val chatState by chatController.uiState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, chatController) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                chatController.onAppBackgrounded()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            chatController.close()
        }
    }

    var currentTab by remember {
        mutableStateOf(JarvisTab.ASSISTANT)
    }

    var prompt by remember {
        mutableStateOf("")
    }

    val speechRecognitionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()

            if (!spokenText.isNullOrBlank()) {
                prompt = if (prompt.isBlank()) {
                    spokenText
                } else {
                    "$prompt $spokenText"
                }
            }
        }
    }

    val startSpeechRecognition: () -> Unit = {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "JARVIS에게 말해 보세요")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        try {
            speechRecognitionLauncher.launch(intent)
        } catch (error: ActivityNotFoundException) {
            Toast.makeText(
                context,
                "사용할 수 있는 음성 인식 서비스가 없습니다.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startSpeechRecognition()
        } else {
            Toast.makeText(
                context,
                "음성 입력을 사용하려면 마이크 권한이 필요합니다.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = JBackground,
        bottomBar = {
            JarvisBottomBar(
                selected = currentTab,
                onSelect = { currentTab = it }
            )
        }
    ) { padding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(JBackground)
        ) {

            JarvisTopBar()

            when (currentTab) {

                JarvisTab.ASSISTANT -> {
                    Column(
                        modifier = Modifier.weight(1f)
                    ) {
                        AssistantScreen(
                            state = chatState,
                            modifier = Modifier.weight(1f),
                            onDownload = chatController::startDownload,
                            onCancelDownload = chatController::cancelDownload,
                            onLoad = chatController::loadModel,
                            onToggleBackend = chatController::toggleBackendPreference,
                        )

                        if (chatState.error != null) {
                            Text(
                                text = chatState.error.orEmpty(),
                                color = Color(0xFFFF8B8B),
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(JSurface)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }

                        PromptBar(
                            value = prompt,
                            onValueChange = { prompt = it },
                            enabled = isModelReady(chatState.modelStatus) &&
                                !chatState.isGenerating,
                            isGenerating = chatState.isGenerating,
                            onStop = chatController::cancelResponse,
                            onVoiceInput = {
                                val hasAudioPermission =
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED

                                if (hasAudioPermission) {
                                    startSpeechRecognition()
                                } else {
                                    audioPermissionLauncher.launch(
                                        Manifest.permission.RECORD_AUDIO
                                    )
                                }
                            },
                            onSend = {
                                val text = prompt.trim()
                                if (text.isNotEmpty()) {
                                    if (chatController.sendMessage(text)) {
                                        prompt = ""
                                    }
                                }
                            }
                        )
                    }
                }

                JarvisTab.WORKSPACE -> {
                    WorkspaceScreen(
                        modifier = Modifier.weight(1f)
                    )
                }

                JarvisTab.PROJECTS -> {
                    ProjectsScreen(
                        modifier = Modifier.weight(1f)
                    )
                }

                JarvisTab.SETTINGS -> {
                    JarvisSettingsScreen(
                        onOpenSettings = onOpenSettings,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun JarvisTopBar() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JBackground)
            .padding(horizontal = 18.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "JARVIS CODE",
                color = JText,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )

            Text(
                text = "PERSONAL AI DEVELOPMENT SYSTEM",
                color = JMuted,
                fontSize = 9.sp,
                letterSpacing = 1.5.sp
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .border(
                    1.dp,
                    JCyan.copy(alpha = 0.4f),
                    RoundedCornerShape(30.dp)
                )
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .background(Color(0xFF45E6A1), CircleShape)
            )

            Spacer(Modifier.width(7.dp))

            Text(
                "LOCAL",
                color = JCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }

    Divider(color = JBorder)
}

@Composable
private fun AssistantScreen(
    state: GemmaChatUiState,
    modifier: Modifier = Modifier,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onLoad: () -> Unit,
    onToggleBackend: () -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(20.dp))

        Text(
            "GEMMA 4 E4B · OFFLINE",
            color = JCyan,
            fontSize = 10.sp,
            letterSpacing = 3.sp
        )

        Spacer(Modifier.height(12.dp))

        JarvisOrb()

        Spacer(Modifier.height(12.dp))

        Text(
            "Good evening, Developer.",
            color = JText,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(Modifier.height(6.dp))

        Text(
            "무엇을 도와드릴까요?",
            color = JMuted,
            fontSize = 14.sp
        )

        Spacer(Modifier.height(24.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            InfoCard(
                "AI ENGINE",
                when (state.modelStatus) {
                    GemmaModelStatus.Checking -> "CHECKING"
                    GemmaModelStatus.Missing -> "DOWNLOAD"
                    is GemmaModelStatus.Paused -> "PAUSED"
                    is GemmaModelStatus.Downloading -> "DOWNLOAD"
                    GemmaModelStatus.Ready -> "READY"
                    is GemmaModelStatus.Loading -> "LOADING"
                    is GemmaModelStatus.Loaded -> state.modelStatus.metrics.backend
                    is GemmaModelStatus.Failed -> "ERROR"
                },
                Modifier.weight(1f)
            )
            InfoCard("VOICE", "NEXT", Modifier.weight(1f))
            InfoCard("EDITOR", "READY", Modifier.weight(1f))
        }

        Spacer(Modifier.height(20.dp))

        GemmaModelCard(
            state = state,
            onDownload = onDownload,
            onCancelDownload = onCancelDownload,
            onLoad = onLoad,
            onToggleBackend = onToggleBackend,
        )

        Spacer(Modifier.height(25.dp))

        SectionTitle("QUICK COMMANDS")

        Spacer(Modifier.height(12.dp))

        QuickCommand("코드 작성", "Create code")
        QuickCommand("코드 설명", "Explain code")
        QuickCommand("오류 분석", "Analyze errors")
        QuickCommand("프로젝트 생성", "Create project")

        if (state.messages.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))

            SectionTitle("CONVERSATION")

            Spacer(Modifier.height(12.dp))

            state.messages.forEach { message ->
                MessageBubble(message)
                Spacer(Modifier.height(10.dp))
            }
        }

        Spacer(Modifier.height(15.dp))
    }
}

@Composable
private fun JarvisOrb() {
    val transition = rememberInfiniteTransition(
        label = "jarvis_orb"
    )

    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                12000,
                easing = LinearEasing
            )
        ),
        label = "orb_rotation"
    )

    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_pulse"
    )

    Box(
        modifier = Modifier.size(190.dp),
        contentAlignment = Alignment.Center
    ) {

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .rotate(rotation)
        ) {
            val stroke = 2.dp.toPx()

            drawCircle(
                color = JCyan.copy(alpha = 0.22f),
                style = Stroke(width = stroke)
            )

            drawArc(
                color = JCyan,
                startAngle = 20f,
                sweepAngle = 85f,
                useCenter = false,
                topLeft = Offset(4f, 4f),
                size = Size(
                    size.width - 8f,
                    size.height - 8f
                ),
                style = Stroke(width = stroke * 2)
            )

            drawArc(
                color = JBlue,
                startAngle = 190f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = Offset(4f, 4f),
                size = Size(
                    size.width - 8f,
                    size.height - 8f
                ),
                style = Stroke(width = stroke * 2)
            )
        }

        Box(
            modifier = Modifier
                .size(145.dp)
                .border(
                    1.dp,
                    JCyan.copy(alpha = 0.35f),
                    CircleShape
                )
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF164E70),
                            Color(0xFF0B1B2B),
                            JBackground
                        ),
                        radius = 250f
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    Icons.Default.AutoAwesome,
                    contentDescription = "JARVIS",
                    tint = JCyan.copy(alpha = pulse),
                    modifier = Modifier.size(43.dp)
                )

                Spacer(Modifier.height(7.dp))

                Text(
                    "J.A.R.V.I.S",
                    color = JText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp
                )

                Text(
                    "AI CORE",
                    color = JCyan,
                    fontSize = 9.sp,
                    letterSpacing = 2.sp
                )
            }
        }
    }
}

@Composable
private fun InfoCard(
    title: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = JSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JBorder)
    ) {
        Column(
            modifier = Modifier.padding(10.dp)
        ) {
            Text(
                title,
                color = JMuted,
                fontSize = 8.sp,
                letterSpacing = 1.sp
            )

            Spacer(Modifier.height(5.dp))

            Text(
                value,
                color = JCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        color = JCyan,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 2.sp,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun QuickCommand(
    title: String,
    description: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        color = JSurface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.AutoAwesome,
                contentDescription = null,
                tint = JCyan,
                modifier = Modifier.size(20.dp)
            )

            Spacer(Modifier.width(12.dp))

            Column {
                Text(
                    title,
                    color = JText,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Text(
                    description,
                    color = JMuted,
                    fontSize = 10.sp
                )
            }
        }
    }
}

@Composable
private fun GemmaModelCard(
    state: GemmaChatUiState,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onLoad: () -> Unit,
    onToggleBackend: () -> Unit,
) {
    val statusText = when (val status = state.modelStatus) {
        GemmaModelStatus.Checking -> "저장된 모델 확인 중..."
        GemmaModelStatus.Missing -> "앱에 포함되지 않습니다. 다운로드를 시작해 주세요."
        is GemmaModelStatus.Paused ->
            "다운로드가 중단되었습니다. ${formatModelBytes(status.downloadedBytes)} 저장됨."
        is GemmaModelStatus.Downloading ->
            "Gemma 4 E4B 다운로드 중 · ${formatModelBytes(status.downloadedBytes)} / 3.66 GB"
        GemmaModelStatus.Ready -> "모델 다운로드 완료 · 첫 질문에서 엔진을 초기화합니다."
        is GemmaModelStatus.Loading -> "${status.backend} 엔진 초기화 중..."
        is GemmaModelStatus.Loaded -> "모델 로드 완료 · ${status.metrics.backend} backend"
        is GemmaModelStatus.Failed -> status.message
    }
    val downloadedBytes = when (val status = state.modelStatus) {
        is GemmaModelStatus.Paused -> status.downloadedBytes
        is GemmaModelStatus.Downloading -> status.downloadedBytes
        is GemmaModelStatus.Failed -> status.downloadedBytes
        else -> 0L
    }
    val isDownloading = state.modelStatus is GemmaModelStatus.Downloading
    val isFailed = state.modelStatus is GemmaModelStatus.Failed
    val hasInstalledModel = isModelReady(state.modelStatus) ||
        (state.modelStatus is GemmaModelStatus.Failed && state.modelStatus.modelInstalled)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = JSurface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, JBorder),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                "GEMMA 4 E4B · LITERT-LM",
                color = JCyan,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(statusText, color = JText, fontSize = 12.sp)

            if (isDownloading || state.modelStatus is GemmaModelStatus.Paused ||
                (isFailed && downloadedBytes > 0L)
            ) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    progress = (downloadedBytes.toFloat() / GEMMA4_E4B_SIZE_BYTES)
                        .coerceIn(0f, 1f),
                    modifier = Modifier.fillMaxWidth(),
                    color = JCyan,
                    trackColor = JSurface2,
                )
                Text(
                    "${formatModelBytes(downloadedBytes)} / 3.66 GB",
                    color = JMuted,
                    fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (state.modelStatus is GemmaModelStatus.Loaded) {
                val metrics = state.modelStatus.metrics
                Spacer(Modifier.height(8.dp))
                Text(
                    text = buildString {
                        append("MTP ")
                        append(if (metrics.mtpEnabled) "ON" else "OFF")
                        append(" · init ")
                        append(metrics.initializationMillis)
                        append(" ms · app PSS ")
                        append(metrics.appPssMegabytes)
                        append(" MB · free RAM ")
                        append(metrics.availableRamMegabytes)
                        append(" MB · thermal ")
                        append(metrics.thermalStatus)
                        metrics.charactersPerSecond?.let {
                            append(" · ")
                            append(String.format(Locale.getDefault(), "%.1f char/s", it))
                        }
                    },
                    color = JMuted,
                    fontSize = 10.sp,
                )
            }

            Spacer(Modifier.height(10.dp))
            when {
                state.modelStatus is GemmaModelStatus.Checking ||
                    state.modelStatus is GemmaModelStatus.Loading -> Unit
                isDownloading -> OutlinedButton(onClick = onCancelDownload) {
                    Text("다운로드 일시 중지")
                }
                hasInstalledModel -> Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.modelStatus !is GemmaModelStatus.Loaded) {
                        Button(onClick = onLoad) { Text("모델 불러오기") }
                    }
                    OutlinedButton(
                        onClick = onToggleBackend,
                        enabled = !state.isGenerating,
                    ) {
                        Text(
                            if (state.backendPreference == GemmaBackendPreference.GPU_FIRST) {
                                "CPU 성능 비교"
                            } else {
                                "GPU 우선 사용"
                            }
                        )
                    }
                }
                else -> Button(onClick = onDownload) {
                    Text(
                        if (downloadedBytes > 0L) "다운로드 이어받기" else "Gemma 4 E4B 다운로드"
                    )
                }
            }
        }
    }
}

private fun formatModelBytes(bytes: Long): String =
    String.format(Locale.getDefault(), "%.2f GB", bytes.toDouble() / (1024.0 * 1024.0 * 1024.0))

private fun isModelReady(status: GemmaModelStatus): Boolean =
    status is GemmaModelStatus.Ready || status is GemmaModelStatus.Loaded

@Composable
private fun MessageBubble(message: GemmaChatMessage) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.isUser) {
            Arrangement.End
        } else {
            Arrangement.Start
        }
    ) {
        Surface(
            color = if (message.isUser) {
                Color(0xFF123C5B)
            } else {
                JSurface2
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, JBorder)
        ) {
            Text(
                text = message.text.ifEmpty { if (message.isUser) "" else "생각 중..." },
                color = JText,
                fontSize = 12.sp,
                modifier = Modifier.padding(12.dp)
            )
        }
    }
}

@Composable
private fun PromptBar(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    isGenerating: Boolean,
    onStop: () -> Unit,
    onVoiceInput: () -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JSurface)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            enabled = enabled,
            placeholder = {
                Text(
                    "Gemma 4에게 메시지 보내기...",
                    color = JMuted,
                    fontSize = 12.sp
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(15.dp)
        )

        Spacer(Modifier.width(7.dp))

        IconButton(
            onClick = onVoiceInput,
            modifier = Modifier
                .size(42.dp)
                .background(JSurface2, CircleShape)
        ) {
            Icon(
                imageVector = Icons.Default.Mic,
                contentDescription = "음성 입력",
                tint = JCyan,
            )
        }

        Spacer(Modifier.width(7.dp))

        IconButton(
            onClick = if (isGenerating) onStop else onSend,
            enabled = isGenerating || enabled,
            modifier = Modifier
                .size(48.dp)
                .background(if (isGenerating) Color(0xFFFF7474) else JCyan, CircleShape)
        ) {
            Icon(
                imageVector = if (isGenerating) Icons.Default.Stop else Icons.Default.Send,
                contentDescription = if (isGenerating) "응답 중단" else "메시지 전송",
                tint = JBackground,
            )
        }
    }
}

@Composable
private fun WorkspaceScreen(
    modifier: Modifier = Modifier
) {
    var code by remember {
        mutableStateOf(
            """
            fun main() {
                println("Hello, JARVIS!")
            }
            """.trimIndent()
        )
    }

    Column(
        modifier = modifier.padding(16.dp)
    ) {
        Text(
            "WORKSPACE",
            color = JCyan,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )

        Spacer(Modifier.height(12.dp))

        Surface(
            color = JSurface2,
            shape = RoundedCornerShape(10.dp)
        ) {
            Text(
                "Main.kt     •     Kotlin",
                color = JText,
                fontSize = 12.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(13.dp)
            )
        }

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = code,
            onValueChange = { code = it },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            textStyle = TextStyle(
                color = JCyan,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp
            ),
            shape = RoundedCornerShape(12.dp)
        )

        Text(
            "모바일 편집기 UI 미리보기 · 파일 저장 연결은 다음 단계",
            color = JMuted,
            fontSize = 10.sp,
            modifier = Modifier.padding(top = 9.dp)
        )
    }
}

@Composable
private fun ProjectsScreen(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
    ) {
        Text(
            "MY PROJECTS",
            color = JCyan,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )

        Spacer(Modifier.height(16.dp))

        ProjectCard(
            "JARVIS CODE",
            "Personal AI Development Assistant",
            "Kotlin · Android"
        )

        ProjectCard(
            "Python Lab",
            "Python learning workspace",
            "Python"
        )

        ProjectCard(
            "Web Studio",
            "HTML · CSS · JavaScript projects",
            "Web"
        )
    }
}

@Composable
private fun ProjectCard(
    name: String,
    description: String,
    language: String
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp),
        color = JSurface,
        shape = RoundedCornerShape(15.dp),
        border = BorderStroke(1.dp, JBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Text(
                name,
                color = JText,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(5.dp))

            Text(
                description,
                color = JMuted,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(12.dp))

            Text(
                language,
                color = JCyan,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun JarvisSettingsScreen(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(18.dp)
    ) {
        Text(
            "SYSTEM SETTINGS",
            color = JCyan,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp
        )

        Spacer(Modifier.height(16.dp))

        ProjectCard(
            "AI PROVIDER",
            "OpenAI · Gemini · Groq · OpenRouter",
            "AI ENGINE"
        )

        ProjectCard(
            "VOICE SYSTEM",
            "Speech recognition and voice output",
            "VOICE"
        )

        ProjectCard(
            "APPEARANCE",
            "Dark holographic interface",
            "DISPLAY"
        )

        Button(
            onClick = onOpenSettings,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = JSurface2
            )
        ) {
            Text("기존 Open-Jarvis 설정 열기")
        }
    }
}

@Composable
private fun JarvisBottomBar(
    selected: JarvisTab,
    onSelect: (JarvisTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(JSurface)
            .navigationBarsPadding()
            .padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        JarvisTab.values().forEach { tab ->
            val active = selected == tab

            Column(
                modifier = Modifier
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 7.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.title,
                    tint = if (active) JCyan else JMuted,
                    modifier = Modifier.size(21.dp)
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    tab.title,
                    color = if (active) JCyan else JMuted,
                    fontSize = 8.sp,
                    fontWeight = if (active) {
                        FontWeight.Bold
                    } else {
                        FontWeight.Normal
                    }
                )
            }
        }
    }
}
