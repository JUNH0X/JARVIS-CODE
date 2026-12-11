
package com.openjarvis.ui.coding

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
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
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

private data class ChatMessage(
    val isUser: Boolean,
    val text: String
)

@Composable
fun JarvisCodeHomeScreen(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    var currentTab by remember {
        mutableStateOf(JarvisTab.ASSISTANT)
    }

    var prompt by remember {
        mutableStateOf("")
    }

    var messages by remember {
        mutableStateOf(emptyList<ChatMessage>())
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
                            messages = messages,
                            modifier = Modifier.weight(1f)
                        )

                        PromptBar(
                            value = prompt,
                            onValueChange = { prompt = it },
                            onSend = {
                                val text = prompt.trim()

                                if (text.isNotEmpty()) {
                                    messages = messages +
                                        ChatMessage(true, text) +
                                        ChatMessage(
                                            false,
                                            "JARVIS CODE 화면 테스트 성공! " +
                                                "실제 AI 연결은 다음 단계에서 진행합니다."
                                        )

                                    prompt = ""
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
                "ONLINE",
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
    messages: List<ChatMessage>,
    modifier: Modifier = Modifier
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
            "SYSTEM INITIALIZED",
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
            InfoCard("AI ENGINE", "READY", Modifier.weight(1f))
            InfoCard("VOICE", "NEXT", Modifier.weight(1f))
            InfoCard("EDITOR", "READY", Modifier.weight(1f))
        }

        Spacer(Modifier.height(25.dp))

        SectionTitle("QUICK COMMANDS")

        Spacer(Modifier.height(12.dp))

        QuickCommand("코드 작성", "Create code")
        QuickCommand("코드 설명", "Explain code")
        QuickCommand("오류 분석", "Analyze errors")
        QuickCommand("프로젝트 생성", "Create project")

        if (messages.isNotEmpty()) {
            Spacer(Modifier.height(22.dp))

            SectionTitle("CONVERSATION")

            Spacer(Modifier.height(12.dp))

            messages.forEach { message ->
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
private fun MessageBubble(message: ChatMessage) {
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
                text = message.text,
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
    onSend: () -> Unit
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
            placeholder = {
                Text(
                    "JARVIS에게 명령하기...",
                    color = JMuted,
                    fontSize = 12.sp
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(15.dp)
        )

        Spacer(Modifier.width(7.dp))

        IconButton(
            onClick = onSend,
            modifier = Modifier
                .size(48.dp)
                .background(JCyan, CircleShape)
        ) {
            Icon(
                Icons.Default.Send,
                contentDescription = "전송",
                tint = JBackground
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
