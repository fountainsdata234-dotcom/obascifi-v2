package com.example.game.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.game.model.HudControlPlacement
import com.example.game.model.HudElementId
import com.example.game.model.defaultHudLayout
import com.example.ui.theme.CrimsonThreat
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.ShieldEmerald
import com.example.ui.theme.SlateGlass
import com.example.ui.theme.SlateSurface
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.TitaniumBorder
import kotlin.math.roundToInt

@Composable
fun HudLayoutEditorOverlay(
    initialLayout: Map<HudElementId, HudControlPlacement>,
    onSave: (Map<HudElementId, HudControlPlacement>) -> Unit,
    onCancel: () -> Unit
) {
    val defaults = remember { defaultHudLayout() }
    var draft by remember(initialLayout) { mutableStateOf(initialLayout.toMap()) }
    var selectedId by remember { mutableStateOf(HudElementId.FIRE_BUTTON) }
    val selectedPlacement = draft[selectedId] ?: defaults.getValue(selectedId)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianVoid.copy(alpha = 0.56f))
    ) {
        // Alignment grid overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cols = 8
            val rows = 5
            val lineColor = TacticalCyan.copy(alpha = 0.09f)
            for (c in 1 until cols) {
                val x = size.width * (c / cols.toFloat())
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            for (r in 1 until rows) {
                val y = size.height * (r / rows.toFloat())
                drawLine(lineColor, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
        }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            val density = LocalDensity.current
            val containerW = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val containerH = with(density) { maxHeight.toPx().coerceAtLeast(1f) }

            val orderedIds = HudElementId.entries
            val placements = orderedIds.map { draft[it] ?: defaults.getValue(it) }

            Layout(
                modifier = Modifier.fillMaxSize(),
                content = {
                    orderedIds.forEach { id ->
                        val p = draft[id] ?: defaults.getValue(id)
                        val isSelected = id == selectedId
                        val borderColor = if (isSelected) TacticalCyan else TitaniumBorder.copy(alpha = 0.7f)
                        val dragModifier = Modifier
                            .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(
                                color = if (isSelected) TacticalCyan.copy(alpha = 0.14f) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .padding(3.dp)
                            .pointerInput(id) {
                                detectTapGestures { selectedId = id }
                            }
                            .pointerInput(id, containerW, containerH) {
                                detectDragGestures(
                                    onDragStart = { selectedId = id },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        val cur = draft[id] ?: defaults.getValue(id)
                                        val nextX = (cur.normX + dragAmount.x / containerW).coerceIn(0.05f, 0.95f)
                                        val nextY = (cur.normY + dragAmount.y / containerH).coerceIn(0.06f, 0.94f)
                                        draft = draft.toMutableMap().apply {
                                            put(id, cur.copy(normX = nextX, normY = nextY))
                                        }
                                    }
                                )
                            }
                            .testTag("hud_edit_${id.name.lowercase()}")

                        Box(modifier = dragModifier) {
                            EditableHudControlPreview(id = id, scale = p.scale)
                        }
                    }
                }
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val placeables = measurables.map { it.measure(loose) }
                val w = constraints.maxWidth
                val h = constraints.maxHeight
                layout(w, h) {
                    placeables.forEachIndexed { idx, placeable ->
                        val pl = placements[idx]
                        val cx = (pl.normX * w).roundToInt()
                        val cy = (pl.normY * h).roundToInt()
                        val x = (cx - placeable.width / 2).coerceIn(0, (w - placeable.width).coerceAtLeast(0))
                        val y = (cy - placeable.height / 2).coerceIn(0, (h - placeable.height).coerceAtLeast(0))
                        placeable.placeRelative(x, y)
                    }
                }
            }

            // Center compact inspector panel
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(min = 320.dp, max = 440.dp),
                shape = RoundedCornerShape(14.dp),
                color = SlateSurface.copy(alpha = 0.94f),
                border = BorderStroke(1.2.dp, TacticalCyan.copy(alpha = 0.65f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.OpenWith,
                                contentDescription = null,
                                tint = TacticalCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Column {
                                Text(
                                    text = "HUD LAYOUT EDITOR",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = TextPrimary
                                )
                                Text(
                                    text = "Drag any control · Tap to resize",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = TacticalCyan.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, TacticalCyan.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = selectedId.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = TacticalCyan,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val nextScale = (selectedPlacement.scale - 0.1f).coerceIn(0.65f, 1.65f)
                                draft = draft.toMutableMap().apply {
                                    put(selectedId, selectedPlacement.copy(scale = nextScale))
                                }
                            },
                            modifier = Modifier.testTag("hud_scale_down_button")
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Decrease control size", tint = TextPrimary)
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("SIZE", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                                Text(
                                    text = "${(selectedPlacement.scale * 100).roundToInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SolarAmber
                                )
                            }
                            Slider(
                                value = selectedPlacement.scale,
                                onValueChange = { s ->
                                    draft = draft.toMutableMap().apply {
                                        put(selectedId, selectedPlacement.copy(scale = s.coerceIn(0.65f, 1.65f)))
                                    }
                                },
                                valueRange = 0.65f..1.65f,
                                colors = SliderDefaults.colors(
                                    thumbColor = TacticalCyan,
                                    activeTrackColor = TacticalCyan
                                )
                            )
                        }

                        IconButton(
                            onClick = {
                                val nextScale = (selectedPlacement.scale + 0.1f).coerceIn(0.65f, 1.65f)
                                draft = draft.toMutableMap().apply {
                                    put(selectedId, selectedPlacement.copy(scale = nextScale))
                                }
                            },
                            modifier = Modifier.testTag("hud_scale_up_button")
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Increase control size", tint = TextPrimary)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { draft = defaults.toMap() },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("reset_hud_layout_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, SolarAmber.copy(alpha = 0.7f))
                        ) {
                            Icon(
                                imageVector = Icons.Filled.RestartAlt,
                                contentDescription = "Reset HUD layout",
                                tint = SolarAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = " RESET",
                                style = MaterialTheme.typography.labelLarge,
                                color = SolarAmber
                            )
                        }
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .weight(0.9f)
                                .height(48.dp)
                                .testTag("cancel_hud_layout_button"),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, TitaniumBorder)
                        ) {
                            Text("CANCEL", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        }
                        Button(
                            onClick = { onSave(draft) },
                            modifier = Modifier
                                .weight(1.1f)
                                .height(48.dp)
                                .testTag("save_hud_layout_button"),
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = TacticalCyan,
                                contentColor = ObsidianVoid
                            )
                        ) {
                            Text("SAVE", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditableHudControlPreview(id: HudElementId, scale: Float) {
    when (id) {
        HudElementId.RADAR -> {
            Surface(
                modifier = Modifier.size((94.dp * scale).coerceAtLeast(56.dp)),
                shape = CircleShape,
                color = SlateGlass,
                border = BorderStroke(1.5.dp, TitaniumBorder)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text("RADAR", style = MaterialTheme.typography.labelSmall, color = TacticalCyan)
                }
            }
        }
        HudElementId.SECTOR_BADGE -> {
            Surface(
                modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
                shape = RoundedCornerShape(8.dp),
                color = SlateGlass,
                border = BorderStroke(1.dp, TitaniumBorder)
            ) {
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Text("NEO-METROPOLIS", style = MaterialTheme.typography.labelLarge, color = TacticalCyan)
                    Text("DUSK · 60 FPS", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
            }
        }
        HudElementId.SCOREBOARD -> {
            Surface(
                modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
                shape = RoundedCornerShape(8.dp),
                color = SlateGlass,
                border = BorderStroke(1.dp, TitaniumBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("BLUE 0", style = MaterialTheme.typography.labelLarge, color = TacticalCyan)
                    Text("04:00", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                    Text("RED 0", style = MaterialTheme.typography.labelLarge, color = CrimsonThreat)
                }
            }
        }
        HudElementId.VITALS -> {
            Surface(
                modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
                shape = RoundedCornerShape(8.dp),
                color = SlateGlass,
                border = BorderStroke(1.dp, TitaniumBorder)
            ) {
                Column(
                    modifier = Modifier
                        .width(142.dp)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(TacticalCyan)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(ShieldEmerald)
                    )
                }
            }
        }
        HudElementId.PAUSE_BUTTON -> {
            Surface(
                modifier = Modifier.size((48.dp * scale).coerceAtLeast(48.dp)),
                shape = RoundedCornerShape(10.dp),
                color = SlateGlass,
                border = BorderStroke(1.dp, TitaniumBorder)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Pause, contentDescription = "Pause preview", tint = TextPrimary)
                }
            }
        }
        HudElementId.JOYSTICK -> {
            val sz = (134.dp * scale).coerceAtLeast(86.dp)
            Box(modifier = Modifier.size(sz), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(color = SlateGlass, radius = size.minDimension * 0.46f)
                    drawCircle(color = TacticalCyan, radius = 18.dp.toPx() * scale)
                }
            }
        }
        HudElementId.WEAPON_BAR -> {
            Surface(
                modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
                shape = RoundedCornerShape(8.dp),
                color = SlateGlass,
                border = BorderStroke(1.dp, TacticalCyan)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("PULSE", style = MaterialTheme.typography.labelLarge, color = TacticalCyan)
                    Text("SCATTER", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                    Text("32/32", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
            }
        }
        HudElementId.CROUCH_BUTTON -> PreviewCircleButton(
            sizeDp = (48f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.KeyboardArrowDown,
            tint = TextPrimary
        )
        HudElementId.GRENADE_BUTTON -> PreviewCircleButton(
            sizeDp = (48f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.Whatshot,
            tint = SolarAmber
        )
        HudElementId.RELOAD_BUTTON -> PreviewCircleButton(
            sizeDp = (48f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.Refresh,
            tint = TextPrimary
        )
        HudElementId.AIM_BUTTON -> PreviewCircleButton(
            sizeDp = (54f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.CenterFocusStrong,
            tint = TacticalCyan
        )
        HudElementId.JUMP_BUTTON -> PreviewCircleButton(
            sizeDp = (58f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.FlightTakeoff,
            tint = SolarAmber
        )
        HudElementId.FIRE_BUTTON -> PreviewCircleButton(
            sizeDp = (76f * scale).coerceAtLeast(48f),
            icon = Icons.Filled.GpsFixed,
            tint = CrimsonThreat
        )
    }
}

@Composable
private fun PreviewCircleButton(
    sizeDp: Float,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color
) {
    Surface(
        modifier = Modifier.size(sizeDp.dp),
        shape = CircleShape,
        color = SlateGlass,
        border = BorderStroke(1.5.dp, tint.copy(alpha = 0.7f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size((sizeDp * 0.44f).dp))
        }
    }
}
