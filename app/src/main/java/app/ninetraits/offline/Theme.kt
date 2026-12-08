package app.ninetraits.offline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val Ink = Color(0xFF13191B)
internal val Panel = Color(0xFF1C2527)
internal val Raised = Color(0xFF253134)
internal val Border = Color(0xFF425255)
internal val Paper = Color(0xFFF8F3EB)
internal val Muted = Color(0xFFB6C4C2)
internal val Peach = Color(0xFFF9AA83)
internal val Mint = Color(0xFFA8DCCD)

@Composable
fun NineTraitsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Peach, onPrimary = Color(0xFF2C180F),
            secondary = Mint, onSecondary = Color(0xFF102923),
            background = Ink, onBackground = Paper, surface = Panel, onSurface = Paper,
            surfaceVariant = Raised, onSurfaceVariant = Muted, outline = Border,
            secondaryContainer = Color(0xFF314741), onSecondaryContainer = Mint,
            primaryContainer = Color(0xFF52352A), onPrimaryContainer = Color(0xFFFFDBC9),
        ),
        content = content,
    )
}

@Composable
internal fun AppMark() {
    Box(
        Modifier.size(42.dp).background(Raised, RoundedCornerShape(13.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(23.dp)) {
            val step = size.width / 3
            val side = step * .73f
            for (index in 0..8) {
                drawRoundRect(
                    color = if (index in listOf(1, 2, 4, 6, 7)) Peach else Border,
                    topLeft = Offset((index % 3) * step + (step - side) / 2, (index / 3) * step + (step - side) / 2),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(1.3.dp.toPx()),
                )
            }
        }
    }
}

internal fun feeColor(cost: Int) = when (cost) {
    1 -> Color(0xFFC1CBCB)
    2 -> Color(0xFF9CD6AC)
    3 -> Color(0xFF94C8F3)
    4 -> Color(0xFFD6ADE8)
    else -> Color(0xFFFFCF88)
}
