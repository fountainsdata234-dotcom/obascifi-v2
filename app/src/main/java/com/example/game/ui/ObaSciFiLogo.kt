package com.example.game.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.SolarAmber
import com.example.ui.theme.TacticalCyan
import com.example.ui.theme.TextPrimary

/**
 * Custom geometric sci-fi wordmark for "OBA V2".
 * The 'A' is rendered strictly without a crossbar dash or bottom base—forming
 * a sharp open apex triangle (chevron / Λ).
 */
@Composable
fun ObaSciFiLogo(
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
    showSubtitle: Boolean = true
) {
    val wordmarkWidth = height * 3.15f
    val badgeShape = GenericShape { size, _ ->
        val skew = size.height * 0.22f
        moveTo(skew, 0f)
        lineTo(size.width, 0f)
        lineTo(size.width - skew, size.height)
        lineTo(0f, size.height)
        close()
    }

    Column(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "OBA V2"
        },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .width(wordmarkWidth)
                    .height(height)
            ) {
                val h = size.height
                val w = size.width

                // Normalized letter layout across width:
                // [O] gap [B] gap [Λ]
                val letterW = w * 0.285f
                val gap = w * 0.0725f
                val stroke = h * 0.185f
                val chamfer = h * 0.20f

                val metalBrush = Brush.verticalGradient(
                    colors = listOf(TextPrimary, TextPrimary.copy(alpha = 0.84f), TacticalCyan.copy(alpha = 0.72f))
                )
                val glowStroke = Stroke(
                    width = stroke * 0.42f,
                    cap = StrokeCap.Butt,
                    join = StrokeJoin.Miter
                )

                // --- 1. LETTER 'O' (Chamfered octagonal tech ring) ---
                val ox = 0f
                val oPath = Path().apply {
                    fillType = PathFillType.EvenOdd
                    // Outer chamfered rect
                    moveTo(ox + chamfer, 0f)
                    lineTo(ox + letterW - chamfer, 0f)
                    lineTo(ox + letterW, chamfer)
                    lineTo(ox + letterW, h - chamfer)
                    lineTo(ox + letterW - chamfer, h)
                    lineTo(ox + chamfer, h)
                    lineTo(ox, h - chamfer)
                    lineTo(ox, chamfer)
                    close()

                    // Inner cutout
                    val ic = chamfer * 0.55f
                    moveTo(ox + stroke + ic, stroke)
                    lineTo(ox + letterW - stroke - ic, stroke)
                    lineTo(ox + letterW - stroke, stroke + ic)
                    lineTo(ox + letterW - stroke, h - stroke - ic)
                    lineTo(ox + letterW - stroke - ic, h - stroke)
                    lineTo(ox + stroke + ic, h - stroke)
                    lineTo(ox + stroke, h - stroke - ic)
                    lineTo(ox + stroke, stroke + ic)
                    close()
                }
                drawPath(path = oPath, color = TacticalCyan.copy(alpha = 0.28f), style = glowStroke)
                drawPath(path = oPath, brush = metalBrush)
                // Micro energy core bar inside 'O'
                drawLine(
                    color = TacticalCyan,
                    start = Offset(ox + letterW * 0.5f, h * 0.34f),
                    end = Offset(ox + letterW * 0.5f, h * 0.66f),
                    strokeWidth = stroke * 0.28f,
                    cap = StrokeCap.Round
                )

                // --- 2. LETTER 'B' (Segmented tactical armor chambers) ---
                val bx = letterW + gap
                val midY = h * 0.50f
                val splitHalf = h * 0.045f
                val bTopPath = Path().apply {
                    fillType = PathFillType.EvenOdd
                    val rightUpper = bx + letterW * 0.92f
                    val upperChamfer = chamfer * 0.85f
                    moveTo(bx, 0f)
                    lineTo(rightUpper - upperChamfer, 0f)
                    lineTo(rightUpper, upperChamfer)
                    lineTo(rightUpper, midY - splitHalf - upperChamfer * 0.45f)
                    lineTo(rightUpper - upperChamfer * 0.65f, midY - splitHalf)
                    lineTo(bx, midY - splitHalf)
                    close()

                    // Upper inner chamber
                    val ix0 = bx + stroke
                    val ix1 = rightUpper - stroke * 0.92f
                    val iy0 = stroke * 0.86f
                    val iy1 = midY - splitHalf - stroke * 0.62f
                    if (ix1 > ix0 && iy1 > iy0) {
                        moveTo(ix0, iy0)
                        lineTo(ix1 - icOr(chamfer * 0.3f), iy0)
                        lineTo(ix1, iy0 + chamfer * 0.3f)
                        lineTo(ix1, iy1)
                        lineTo(ix0, iy1)
                        close()
                    }
                }
                val bBotPath = Path().apply {
                    fillType = PathFillType.EvenOdd
                    val rightLower = bx + letterW
                    val lowerChamfer = chamfer * 0.85f
                    moveTo(bx, midY + splitHalf)
                    lineTo(rightLower - lowerChamfer * 0.65f, midY + splitHalf)
                    lineTo(rightLower, midY + splitHalf + lowerChamfer * 0.45f)
                    lineTo(rightLower, h - lowerChamfer)
                    lineTo(rightLower - lowerChamfer, h)
                    lineTo(bx, h)
                    close()

                    // Lower inner chamber
                    val ix0 = bx + stroke
                    val ix1 = rightLower - stroke * 0.92f
                    val iy0 = midY + splitHalf + stroke * 0.62f
                    val iy1 = h - stroke * 0.86f
                    if (ix1 > ix0 && iy1 > iy0) {
                        moveTo(ix0, iy0)
                        lineTo(ix1, iy0)
                        lineTo(ix1, iy1 - chamfer * 0.3f)
                        lineTo(ix1 - chamfer * 0.3f, iy1)
                        lineTo(ix0, iy1)
                        close()
                    }
                }
                drawPath(path = bTopPath, color = TacticalCyan.copy(alpha = 0.28f), style = glowStroke)
                drawPath(path = bBotPath, color = TacticalCyan.copy(alpha = 0.28f), style = glowStroke)
                drawPath(path = bTopPath, brush = metalBrush)
                drawPath(path = bBotPath, brush = metalBrush)

                // --- 3. LETTER 'Λ' (Triangle WITHOUT a base & WITHOUT a horizontal dash) ---
                val ax = (letterW + gap) * 2f
                val apexX = ax + letterW * 0.50f
                val legThick = stroke * 1.15f
                val innerApexY = stroke * 1.48f
                val aPath = Path().apply {
                    // Pure open triangle chevron: flat apex tip, sweeping legs, open bottom, NO crossbar
                    moveTo(apexX - legThick * 0.38f, 0f)
                    lineTo(apexX + legThick * 0.38f, 0f)
                    lineTo(ax + letterW, h)
                    lineTo(ax + letterW - legThick, h)
                    lineTo(apexX, innerApexY)
                    lineTo(ax + legThick, h)
                    lineTo(ax, h)
                    close()
                }
                // Cyan energy underline glint ONLY on the apex bevel, never a dash or base
                drawPath(path = aPath, color = TacticalCyan.copy(alpha = 0.36f), style = glowStroke)
                drawPath(path = aPath, brush = metalBrush)
                // Glowing cyan chevron highlight tracking outer legs
                val apexAccent = Path().apply {
                    moveTo(ax + legThick * 0.14f, h * 0.94f)
                    lineTo(apexX, h * 0.06f)
                    lineTo(ax + letterW - legThick * 0.14f, h * 0.94f)
                }
                drawPath(
                    path = apexAccent,
                    color = TacticalCyan.copy(alpha = 0.55f),
                    style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter)
                )
            }

            // Slanted Futuristic "V2" Tech Badge
            Box(
                modifier = Modifier
                    .clip(badgeShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                SolarAmber.copy(alpha = 0.24f),
                                ObsidianVoid.copy(alpha = 0.85f)
                            )
                        )
                    )
                    .border(width = 1.2.dp, color = SolarAmber.copy(alpha = 0.85f), shape = badgeShape)
                    .padding(horizontal = 13.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "V2",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = (height.value * 0.50f).sp,
                        letterSpacing = 1.6.sp
                    ),
                    fontWeight = FontWeight.Bold,
                    color = SolarAmber
                )
            }
        }

        if (showSubtitle) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .background(TacticalCyan, CircleShape)
                )
                Text(
                    text = "ORBITAL BATTLE ARENA // TACTICAL COMBAT",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.8.sp),
                    color = TacticalCyan.copy(alpha = 0.90f)
                )
            }
        }
    }
}

private fun icOr(v: Float): Float = if (v > 0f) v else 0f
