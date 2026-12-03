package to.wim.clauder.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import to.wim.clauder.tasks.ProjectLook

/** A project tint's container and the colour of the icon on it. Each pair meets WCAG AA. */
data class TintPair(val container: Color, val content: Color)

private val light = mapOf(
    ProjectLook.Tint.Green to TintPair(Color(0xFFD3EDE2), Color(0xFF1D5C44)),
    ProjectLook.Tint.Teal to TintPair(Color(0xFFCDEDEE), Color(0xFF12585C)),
    ProjectLook.Tint.Blue to TintPair(Color(0xFFDCE6F7), Color(0xFF234F99)),
    ProjectLook.Tint.Purple to TintPair(Color(0xFFE6E2F7), Color(0xFF4B3F99)),
    ProjectLook.Tint.Pink to TintPair(Color(0xFFF7DDEA), Color(0xFF8A2457)),
    ProjectLook.Tint.Red to TintPair(Color(0xFFFADBD8), Color(0xFF9A2A22)),
    ProjectLook.Tint.Orange to TintPair(Color(0xFFFBE3CF), Color(0xFF8A4512)),
    ProjectLook.Tint.Yellow to TintPair(Color(0xFFF5EBC4), Color(0xFF6B5300)),
    ProjectLook.Tint.Gray to TintPair(Color(0xFFE6E3DE), Color(0xFF4A4540)),
)

private val dark = mapOf(
    ProjectLook.Tint.Green to TintPair(Color(0xFF1F3A30), Color(0xFFA6DBC4)),
    ProjectLook.Tint.Teal to TintPair(Color(0xFF183A3C), Color(0xFF9FDCDE)),
    ProjectLook.Tint.Blue to TintPair(Color(0xFF22324F), Color(0xFFB6CBF2)),
    ProjectLook.Tint.Purple to TintPair(Color(0xFF2F2A4F), Color(0xFFCBC2F5)),
    ProjectLook.Tint.Pink to TintPair(Color(0xFF47243A), Color(0xFFF2B6D2)),
    ProjectLook.Tint.Red to TintPair(Color(0xFF4A2420), Color(0xFFF5B4AD)),
    ProjectLook.Tint.Orange to TintPair(Color(0xFF47301F), Color(0xFFF5C29A)),
    ProjectLook.Tint.Yellow to TintPair(Color(0xFF3D3518), Color(0xFFE8D58A)),
    ProjectLook.Tint.Gray to TintPair(Color(0xFF33302D), Color(0xFFD3CDC6)),
)

/** The colours of [tint] in the current theme; the app's own secondary pair for [ProjectLook.Tint.Default]. */
@Composable
@ReadOnlyComposable
fun tintColors(tint: ProjectLook.Tint): TintPair {
    val scheme = MaterialTheme.colorScheme
    val table = if (scheme.surface.luminance() < 0.5f) dark else light
    return table[tint] ?: TintPair(scheme.secondaryContainer, scheme.onSecondaryContainer)
}

/** The light-theme colours of [tint], for places outside the app's theme such as launcher shortcuts; null for the default tint. */
fun lightTint(tint: ProjectLook.Tint): TintPair? = light[tint]
