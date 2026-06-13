package ai.frankenai.desktop.ui.screen

import ai.frankenai.desktop.ui.theme.AppColors
import ai.frankenai.desktop.util.string
import androidx.compose.animation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.util.Stack
import javax.imageio.ImageIO

data class StrokeData(
    val points: List<Offset>,
    val color: Color,
    val width: Float,
    val isEraser: Boolean
)

@Composable
fun CanvasScreen() {
    var strokes by remember { mutableStateOf(listOf<StrokeData>()) }
    var currentStroke by remember { mutableStateOf<StrokeData?>(null) }
    var undoStack by remember { mutableStateOf(Stack<List<StrokeData>>()) }
    var redoStack by remember { mutableStateOf(Stack<List<StrokeData>>()) }
    var selectedColor by remember { mutableStateOf(AppColors.OnBackground) }
    var strokeWidth by remember { mutableStateOf(4f) }
    var isEraser by remember { mutableStateOf(false) }
    var showColorPicker by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var saveMessage by remember { mutableStateOf("") }
    var canvasWidth by remember { mutableStateOf(1f) }
    var canvasHeight by remember { mutableStateOf(1f) }

    val canvasBackgroundColor = Color(0xFF1E1E2E)

    val colorPalette = listOf(
        Color(0xFFCDD6F4), Color(0xFFF38BA8), Color(0xFFF9E2AF),
        Color(0xFFA6E3A1), Color(0xFF94E2D5), Color(0xFF89B4FA),
        Color(0xFFCBA6F7), Color(0xFFF5C2E7), Color(0xFF6C7086),
        Color(0xFF585B70), Color(0xFF45475A), Color(0xFF313244),
    )

    val strokeWidths = listOf(2f, 4f, 8f, 14f, 22f)

    Column(modifier = Modifier.fillMaxSize().background(AppColors.Background)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AppColors.Surface)
                .border(width = 1.dp, color = AppColors.SidePanelBorder)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { isEraser = false },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Pen",
                    tint = if (!isEraser) AppColors.Primary else AppColors.OnSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }

            IconButton(
                onClick = { isEraser = true },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Filled.AutoFixHigh,
                    contentDescription = "Eraser",
                    tint = if (isEraser) AppColors.Primary else AppColors.OnSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }

            VerticalDivider(modifier = Modifier.height(16.dp).padding(horizontal = 4.dp), color = AppColors.Outline)

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                colorPalette.take(6).forEach { color ->
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (color == selectedColor && !isEraser) {
                                    Modifier.border(2.dp, AppColors.Primary, CircleShape)
                                } else Modifier
                            )
                            .clickable(interactionSource = interactionSource, indication = null) {
                                selectedColor = color
                                isEraser = false
                            }
                    )
                }
            }

            IconButton(
                onClick = { showColorPicker = !showColorPicker },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(
                    Icons.Filled.Palette,
                    contentDescription = "More",
                    tint = if (showColorPicker) AppColors.Primary else AppColors.OnSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }

            VerticalDivider(modifier = Modifier.height(16.dp).padding(horizontal = 4.dp), color = AppColors.Outline)

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                strokeWidths.forEach { width ->
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (strokeWidth == width && !isEraser) AppColors.PrimaryContainer else Color.Transparent)
                            .clickable(interactionSource = interactionSource, indication = null) {
                                strokeWidth = width
                                isEraser = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size((width * 0.6f).dp.coerceAtMost(14.dp))
                                .clip(CircleShape)
                                .background(if (strokeWidth == width && !isEraser) AppColors.Primary else AppColors.OnSurfaceVariant)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = {
                    if (strokes.isNotEmpty()) {
                        undoStack.push(strokes)
                        redoStack.clear()
                        strokes = strokes.dropLast(1)
                    }
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.Undo, contentDescription = "Undo", tint = if (strokes.isNotEmpty()) AppColors.OnSurfaceVariant else AppColors.Outline, modifier = Modifier.size(14.dp))
            }

            IconButton(
                onClick = {
                    if (redoStack.isNotEmpty()) {
                        val restored = redoStack.pop()
                        undoStack.push(strokes)
                        strokes = restored
                    }
                },
                enabled = redoStack.isNotEmpty(),
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.Redo, contentDescription = "Redo", tint = if (redoStack.isNotEmpty()) AppColors.OnSurfaceVariant else AppColors.Outline, modifier = Modifier.size(14.dp))
            }

            IconButton(
                onClick = {
                    if (strokes.isNotEmpty()) {
                        undoStack.push(strokes)
                        redoStack.clear()
                        strokes = emptyList()
                    }
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear", tint = if (strokes.isNotEmpty()) AppColors.Error else AppColors.Outline, modifier = Modifier.size(14.dp))
            }

            IconButton(
                onClick = { showSaveDialog = true },
                modifier = Modifier.size(28.dp)
            ) {
                Icon(Icons.Filled.Save, contentDescription = "Save", tint = AppColors.Primary, modifier = Modifier.size(14.dp))
            }
        }

        AnimatedVisibility(
            visible = showColorPicker,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(AppColors.Surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                colorPalette.forEach { color ->
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (color == selectedColor && !isEraser) {
                                    Modifier.border(2.dp, AppColors.Primary, CircleShape)
                                } else Modifier
                            )
                            .clickable(interactionSource = interactionSource, indication = null) {
                                selectedColor = color
                                isEraser = false
                                showColorPicker = false
                            }
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(8.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .background(canvasBackgroundColor)
                .border(1.dp, AppColors.SidePanelBorder, MaterialTheme.shapes.extraSmall)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { offset ->
                                undoStack.push(strokes.toList())
                                redoStack.clear()
                                currentStroke = StrokeData(
                                    points = listOf(offset),
                                    color = if (isEraser) canvasBackgroundColor else selectedColor,
                                    width = if (isEraser) strokeWidth * 4 else strokeWidth,
                                    isEraser = isEraser
                                )
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                currentStroke?.let { stroke ->
                                    currentStroke = stroke.copy(points = stroke.points + change.position)
                                }
                            },
                            onDragEnd = {
                                currentStroke?.let { stroke ->
                                    strokes = strokes + stroke
                                    currentStroke = null
                                }
                            },
                            onDragCancel = {
                                currentStroke = null
                            }
                        )
                    }
            ) {
                canvasWidth = size.width
                canvasHeight = size.height
                drawRect(color = canvasBackgroundColor)
                strokes.forEach { stroke -> drawStroke(stroke) }
                currentStroke?.let { stroke -> drawStroke(stroke) }
            }

            if (strokes.isEmpty() && currentStroke == null) {
                Text(
                    "Draw here...",
                    color = AppColors.OutlineVariant,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false; saveMessage = "" },
            title = { Text(string("save"), color = AppColors.OnSurface) },
            text = {
                if (saveMessage.isNotEmpty()) {
                    Text(saveMessage, color = AppColors.OnSurfaceVariant, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                } else {
                    Text("Save your drawing as PNG image?", color = AppColors.OnSurfaceVariant, fontSize = 13.sp)
                }
            },
            confirmButton = {
                if (saveMessage.isEmpty()) {
                    TextButton(onClick = {
                        try {
                            val width = 1920
                            val height = 1080
                            val dir = File(System.getProperty("user.home"), "frankenAI/canvas")
                            dir.mkdirs()
                            val file = File(dir, "drawing_${System.currentTimeMillis()}.png")
                            val bufferedImage = java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_ARGB)
                            val imageCanvas = bufferedImage.createGraphics()
                            imageCanvas.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
                            imageCanvas.color = java.awt.Color(30, 30, 46)
                            imageCanvas.fillRect(0, 0, width, height)

                            strokes.forEach { stroke ->
                                imageCanvas.color = java.awt.Color(stroke.color.red, stroke.color.green, stroke.color.blue, stroke.color.alpha)
                                imageCanvas.stroke = java.awt.BasicStroke(stroke.width, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
                                if (stroke.points.size > 1) {
                                    val xPoints = stroke.points.map { (it.x * width / canvasWidth).toInt() }.toIntArray()
                                    val yPoints = stroke.points.map { (it.y * height / canvasHeight).toInt() }.toIntArray()
                                    if (xPoints.size >= 2) {
                                        imageCanvas.drawPolyline(xPoints, yPoints, xPoints.size)
                                    }
                                } else if (stroke.points.size == 1) {
                                    val p = stroke.points[0]
                                    val sx = p.x * width / canvasWidth
                                    val sy = p.y * height / canvasHeight
                                    imageCanvas.fillOval((sx - stroke.width / 2).toInt(), (sy - stroke.width / 2).toInt(), stroke.width.toInt(), stroke.width.toInt())
                                }
                            }
                            imageCanvas.dispose()
                            ImageIO.write(bufferedImage, "png", file)
                            saveMessage = "Saved: ${file.absolutePath}"
                        } catch (e: Exception) {
                            saveMessage = "Error: ${e.message}"
                        }
                    }) { Text(string("save")) }
                } else {
                    TextButton(onClick = { showSaveDialog = false; saveMessage = "" }) { Text(string("ok")) }
                }
            },
            dismissButton = {
                if (saveMessage.isEmpty()) {
                    TextButton(onClick = { showSaveDialog = false }) { Text(string("cancel")) }
                }
            },
            containerColor = AppColors.Surface
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStroke(stroke: StrokeData) {
    if (stroke.points.size < 2) {
        if (stroke.points.size == 1) {
            drawCircle(
                color = stroke.color,
                radius = stroke.width / 2f,
                center = stroke.points[0]
            )
        }
        return
    }
    for (i in 0 until stroke.points.size - 1) {
        drawLine(
            color = stroke.color,
            start = stroke.points[i],
            end = stroke.points[i + 1],
            strokeWidth = stroke.width,
            cap = StrokeCap.Round
        )
    }
}
