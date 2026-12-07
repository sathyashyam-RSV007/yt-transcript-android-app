package com.example.yttranscript

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// AMOLED palette matching App Interface.png
private val AmoledBlack = Color(0xFF000000)
private val SurfaceDark = Color(0xFF0B0B0C)
private val SurfaceElevated = Color(0xFF141416)
private val OutlineGrey = Color(0xFF5A5A5E)
private val YouTubeRed = Color(0xFFFF0000)
private val ElectricBlue = Color(0xFF1279FF)
private val TitleBlue = Color(0xFF2186FF)
private val TextPrimary = Color(0xFFF2F2F7)
private val TextSecondary = Color(0xFFB5B5BA)
private val TextMuted = Color(0xFF8E8E93)
private val ErrorRed = Color(0xFFFF5A5F)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val saveFileLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(viewModel.uiState.value.transcriptText.toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(this, "Transcript saved", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(this, "Save failed: ${it.localizedMessage}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        handleIncomingIntent(intent)

        setContent {
            YTTranscriptTheme {
                MainScreen(
                    viewModel = viewModel,
                    onSaveClicked = {
                        saveFileLauncher.launch("youtube_transcript_${System.currentTimeMillis()}.txt")
                    },
                    onShareClicked = { text ->
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_TEXT, text)
                            type = "text/plain"
                        }
                        startActivity(Intent.createChooser(shareIntent, "Share Transcript"))
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
            viewModel.fetchTranscript(sharedText)
        }
    }
}

@Composable
fun YTTranscriptTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            background = AmoledBlack,
            surface = SurfaceDark,
            surfaceVariant = SurfaceElevated,
            primary = ElectricBlue,
            onPrimary = Color.White,
            onBackground = TextPrimary,
            onSurface = TextPrimary,
            outline = OutlineGrey
        ),
        content = content
    )
}

@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onSaveClicked: () -> Unit,
    onShareClicked: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    var languageMenuExpanded by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // YouTube Rounded Play Badge
            YouTubeLogoIcon(
                modifier = Modifier.size(width = 76.dp, height = 54.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Single-line Title: "YouTube Transcript"
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = Color.White, fontWeight = FontWeight.Bold)) {
                        append("YouTube ")
                    }
                    withStyle(SpanStyle(color = TitleBlue, fontWeight = FontWeight.Bold)) {
                        append("Transcript")
                    }
                },
                fontSize = 31.sp,
                maxLines = 1,
                softWrap = false,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Paste a YouTube link and get the transcript",
                color = TextSecondary,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(22.dp))

            // URL Input Box
            OutlinedTextField(
                value = uiState.inputUrl,
                onValueChange = { viewModel.onUrlChanged(it) },
                placeholder = {
                    Text(
                        text = "Enter YouTube URL...",
                        color = TextMuted,
                        fontSize = 16.sp
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedBorderColor = ElectricBlue,
                    unfocusedBorderColor = OutlineGrey,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    cursorColor = ElectricBlue
                ),
                leadingIcon = {
                    LinkIcon(
                        color = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Search
                ),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        viewModel.fetchTranscript()
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Primary Action Button
            Button(
                onClick = {
                    focusManager.clearFocus()
                    viewModel.fetchTranscript()
                },
                enabled = !uiState.isLoading,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricBlue,
                    disabledContainerColor = ElectricBlue.copy(alpha = 0.5f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                SearchIcon(
                    color = Color.White,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (uiState.isLoading) "Fetching..." else "Get Transcript",
                    color = Color.White,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Language Dropdown + Timestamps Toggle Row
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                // AMOLED Language Selector Dropdown
                Box(modifier = Modifier.weight(1f)) {
                    val hasLanguages = uiState.availableLanguages.isNotEmpty()
                    val selectedLabel = uiState.selectedLanguage?.label ?: "Language (Auto)"

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SurfaceDark)
                            .border(
                                width = 1.dp,
                                color = if (languageMenuExpanded) ElectricBlue else OutlineGrey.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable(enabled = hasLanguages && !uiState.isLoading) {
                                languageMenuExpanded = true
                            }
                            .padding(horizontal = 12.dp)
                    ) {
                        Text(
                            text = selectedLabel,
                            color = if (hasLanguages) TextPrimary else TextMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        ChevronDownIcon(
                            color = if (hasLanguages) TextSecondary else TextMuted.copy(alpha = 0.5f),
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = languageMenuExpanded,
                        onDismissRequest = { languageMenuExpanded = false },
                        modifier = Modifier
                            .background(SurfaceElevated)
                            .border(1.dp, OutlineGrey.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    ) {
                        uiState.availableLanguages.forEach { option ->
                            val isSelected = option == uiState.selectedLanguage
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        color = if (isSelected) TitleBlue else TextPrimary,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        fontSize = 14.sp
                                    )
                                },
                                onClick = {
                                    languageMenuExpanded = false
                                    viewModel.selectLanguage(option)
                                }
                            )
                        }
                    }
                }

                // Compact Timestamps Toggle Pill
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(SurfaceDark)
                        .border(
                            width = 1.dp,
                            color = if (uiState.includeTimestamps) ElectricBlue else OutlineGrey.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { viewModel.onTimestampsToggled(!uiState.includeTimestamps) }
                        .padding(start = 6.dp, end = 12.dp)
                ) {
                    Checkbox(
                        checked = uiState.includeTimestamps,
                        onCheckedChange = { viewModel.onTimestampsToggled(it) },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ElectricBlue,
                            uncheckedColor = OutlineGrey,
                            checkmarkColor = Color.White
                        ),
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Timestamps",
                        color = if (uiState.includeTimestamps) TextPrimary else TextSecondary,
                        fontSize = 13.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Transcript Output Card
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .border(BorderStroke(1.dp, OutlineGrey), RoundedCornerShape(14.dp))
                    .background(SurfaceDark, RoundedCornerShape(14.dp))
                    .padding(16.dp)
            ) {
                when {
                    uiState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = ElectricBlue,
                                strokeWidth = 3.dp
                            )
                        }
                    }

                    uiState.errorMessage != null -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = uiState.errorMessage.orEmpty(),
                                color = ErrorRed,
                                textAlign = TextAlign.Center,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                        }
                    }

                    uiState.transcriptText.isEmpty() -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DocumentIcon(
                                color = TextSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Transcript will appear here...",
                                color = TextMuted,
                                fontSize = 16.sp
                            )
                        }
                    }

                    else -> {
                        val scrollState = rememberScrollState()
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(scrollState)
                        ) {
                            SelectionContainer {
                                Text(
                                    text = uiState.transcriptText,
                                    color = TextPrimary,
                                    fontSize = 15.sp,
                                    lineHeight = 23.sp
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Bottom Action Bar: Copy | Save | Share
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            ) {
                val hasTranscript = uiState.transcriptText.isNotEmpty()

                BottomActionButton(
                    label = "Copy",
                    modifier = Modifier.weight(1f),
                    icon = { CopyIcon(color = Color.White, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        if (hasTranscript) {
                            val clipboard =
                                context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(
                                ClipData.newPlainText("YouTube Transcript", uiState.transcriptText)
                            )
                            Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Transcript is empty", Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                BottomActionButton(
                    label = "Save",
                    modifier = Modifier.weight(1f),
                    icon = { DownloadIcon(color = Color.White, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        if (hasTranscript) {
                            onSaveClicked()
                        } else {
                            Toast.makeText(context, "Nothing to save", Toast.LENGTH_SHORT).show()
                        }
                    }
                )

                BottomActionButton(
                    label = "Share",
                    modifier = Modifier.weight(1f),
                    icon = { ShareIcon(color = Color.White, modifier = Modifier.size(18.dp)) },
                    onClick = {
                        if (hasTranscript) {
                            onShareClicked(uiState.transcriptText)
                        } else {
                            Toast.makeText(context, "Nothing to share", Toast.LENGTH_SHORT).show()
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun BottomActionButton(
    label: String,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
        modifier = modifier.height(48.dp)
    ) {
        icon()
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

// --- Zero-Dependency Crisp Vector Icons ---

@Composable
private fun YouTubeLogoIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val corner = size.height * 0.28f
        drawRoundRect(
            color = YouTubeRed,
            cornerRadius = CornerRadius(corner, corner)
        )
        val playPath = Path().apply {
            val left = size.width * 0.40f
            val right = size.width * 0.66f
            val top = size.height * 0.28f
            val bottom = size.height * 0.72f
            val centerY = size.height * 0.50f
            moveTo(left, top)
            lineTo(right, centerY)
            lineTo(left, bottom)
            close()
        }
        drawPath(path = playPath, color = Color.White)
    }
}

@Composable
private fun LinkIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.11f
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round)
        rotate(degrees = -45f) {
            val linkH = size.height * 0.34f
            val linkW = size.width * 0.42f
            val topY = (size.height - linkH) / 2f
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.06f, topY),
                size = Size(linkW, linkH),
                cornerRadius = CornerRadius(linkH / 2f, linkH / 2f),
                style = stroke
            )
            drawRoundRect(
                color = color,
                topLeft = Offset(size.width * 0.52f, topY),
                size = Size(linkW, linkH),
                cornerRadius = CornerRadius(linkH / 2f, linkH / 2f),
                style = stroke
            )
            drawLine(
                color = color,
                start = Offset(size.width * 0.36f, size.height * 0.50f),
                end = Offset(size.width * 0.64f, size.height * 0.50f),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun SearchIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.12f
        val radius = size.minDimension * 0.31f
        val center = Offset(size.width * 0.42f, size.height * 0.42f)
        drawCircle(
            color = color,
            radius = radius,
            center = center,
            style = Stroke(width = strokeWidth)
        )
        drawLine(
            color = color,
            start = Offset(center.x + radius * 0.72f, center.y + radius * 0.72f),
            end = Offset(size.width * 0.88f, size.height * 0.88f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun DocumentIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.10f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.14f, size.height * 0.08f),
            size = Size(size.width * 0.72f, size.height * 0.84f),
            cornerRadius = CornerRadius(size.minDimension * 0.14f),
            style = Stroke(width = strokeWidth)
        )
        val lineStart = size.width * 0.30f
        val lineEnd = size.width * 0.70f
        listOf(0.34f, 0.52f, 0.70f).forEach { yFraction ->
            drawLine(
                color = color,
                start = Offset(lineStart, size.height * yFraction),
                end = Offset(lineEnd, size.height * yFraction),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun CopyIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.11f
        val r = CornerRadius(size.minDimension * 0.14f)
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.32f, size.height * 0.12f),
            size = Size(size.width * 0.56f, size.height * 0.68f),
            cornerRadius = r,
            style = Stroke(width = strokeWidth)
        )
        val backPath = Path().apply {
            moveTo(size.width * 0.64f, size.height * 0.88f)
            lineTo(size.width * 0.18f, size.height * 0.88f)
            lineTo(size.width * 0.18f, size.height * 0.28f)
        }
        drawPath(
            path = backPath,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun DownloadIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.12f
        val cx = size.width * 0.50f
        drawLine(
            color = color,
            start = Offset(cx, size.height * 0.14f),
            end = Offset(cx, size.height * 0.66f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
        val arrowPath = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.46f)
            lineTo(cx, size.height * 0.68f)
            lineTo(size.width * 0.72f, size.height * 0.46f)
        }
        drawPath(
            path = arrowPath,
            color = color,
            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
        drawLine(
            color = color,
            start = Offset(size.width * 0.18f, size.height * 0.86f),
            end = Offset(size.width * 0.82f, size.height * 0.86f),
            strokeWidth = strokeWidth,
            cap = StrokeCap.Round
        )
    }
}

@Composable
private fun ShareIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * 0.11f
        val nodeRadius = size.minDimension * 0.13f
        val left = Offset(size.width * 0.22f, size.height * 0.50f)
        val topRight = Offset(size.width * 0.76f, size.height * 0.22f)
        val bottomRight = Offset(size.width * 0.76f, size.height * 0.78f)

        drawLine(color = color, start = left, end = topRight, strokeWidth = strokeWidth)
        drawLine(color = color, start = left, end = bottomRight, strokeWidth = strokeWidth)
        drawCircle(color = color, radius = nodeRadius, center = left)
        drawCircle(color = color, radius = nodeRadius, center = topRight)
        drawCircle(color = color, radius = nodeRadius, center = bottomRight)
    }
}

@Composable
private fun ChevronDownIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val path = Path().apply {
            moveTo(size.width * 0.15f, size.height * 0.32f)
            lineTo(size.width * 0.50f, size.height * 0.70f)
            lineTo(size.width * 0.85f, size.height * 0.32f)
        }
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = size.minDimension * 0.16f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )
    }
}