package com.example.ui.dmz

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CadenceTheme
import com.example.ui.theme.EmeraldOnContainer
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryLight
import com.example.ui.theme.JetBrainsMono

/**
 * Reusable retro ASCII-art graphic ("The Lair") depicting a compact monospace cave entrance
 * in muted slate/grey with a glowing emerald rune inside.
 *
 * Uses fixed density-derived monospace font sizing and [softWrap] = false so line art never
 * wraps or shifts across font-scale settings.
 */
@Composable
fun WizardLairArt(
  modifier: Modifier = Modifier,
) {
  val tokens = CadenceTheme.tokens
  val density = LocalDensity.current

  val rockOuterColor = tokens.needsFg.copy(alpha = if (tokens.isDark) 0.56f else 0.72f)
  val rockInnerColor = tokens.textTertiary.copy(alpha = if (tokens.isDark) 0.78f else 0.80f)
  val emeraldGlow = if (tokens.isDark) EmeraldPrimary else EmeraldPrimaryLight
  val emeraldCore = if (tokens.isDark) EmeraldOnContainer else EmeraldPrimaryLight

  val artText = remember(rockOuterColor, rockInnerColor, emeraldGlow, emeraldCore, tokens.isDark) {
    buildLairAnnotatedArt(
      rockOuter = rockOuterColor,
      rockInner = rockInnerColor,
      emeraldGlow = emeraldGlow,
      emeraldCore = emeraldCore,
      isDark = tokens.isDark,
    )
  }

  val fixedFontSize = with(density) { 11.dp.toSp() }
  val fixedLineHeight = with(density) { 14.dp.toSp() }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .fillMaxWidth()
      .clearAndSetSemantics {}
      .testTag("wizard_lair_ascii_art")
      .drawBehind {
        val glowCenter = Offset(x = size.width * 0.5f, y = size.height * 0.54f)
        val glowRadius = (size.minDimension * 0.62f).coerceAtLeast(1f)
        drawCircle(
          brush = Brush.radialGradient(
            colors = listOf(
              emeraldGlow.copy(alpha = if (tokens.isDark) 0.16f else 0.11f),
              emeraldGlow.copy(alpha = if (tokens.isDark) 0.05f else 0.03f),
              Color.Transparent,
            ),
            center = glowCenter,
            radius = glowRadius,
          ),
          radius = glowRadius,
          center = glowCenter,
        )
      }
      .padding(vertical = 6.dp),
  ) {
    Text(
      text = artText,
      softWrap = false,
      style = TextStyle(
        fontFamily = JetBrainsMono,
        fontWeight = FontWeight.Normal,
        fontSize = fixedFontSize,
        lineHeight = fixedLineHeight,
        letterSpacing = 0.sp,
      ),
    )
  }
}

private fun buildLairAnnotatedArt(
  rockOuter: Color,
  rockInner: Color,
  emeraldGlow: Color,
  emeraldCore: Color,
  isDark: Boolean,
): AnnotatedString {
  val outer = SpanStyle(color = rockOuter)
  val inner = SpanStyle(color = rockInner)
  val aura = SpanStyle(
    color = emeraldGlow.copy(alpha = if (isDark) 0.58f else 0.65f),
    shadow = Shadow(
      color = emeraldGlow.copy(alpha = if (isDark) 0.45f else 0.25f),
      blurRadius = 8f,
    ),
  )
  val runeFrame = SpanStyle(
    color = emeraldGlow,
    fontWeight = FontWeight.SemiBold,
    shadow = Shadow(
      color = emeraldGlow.copy(alpha = if (isDark) 0.78f else 0.35f),
      blurRadius = 11f,
    ),
  )
  val runeCore = SpanStyle(
    color = emeraldCore,
    fontWeight = FontWeight.Bold,
    shadow = Shadow(
      color = emeraldGlow.copy(alpha = if (isDark) 0.95f else 0.45f),
      blurRadius = 16f,
    ),
  )

  return buildAnnotatedString {
    // Line 0 (29 chars)
    append("          ")
    withStyle(outer) { append("_..---.._") }
    append("          \n")

    // Line 1 (29 chars)
    append("        ")
    withStyle(outer) { append(".' ") }
    withStyle(inner) { append("_.---._") }
    withStyle(outer) { append(" '.") }
    append("        \n")

    // Line 2 (29 chars)
    append("       ")
    withStyle(outer) { append("/ ") }
    withStyle(inner) { append(".'  v v  '.") }
    withStyle(outer) { append(" \\") }
    append("       \n")

    // Line 3 (29 chars)
    append("      ")
    withStyle(outer) { append("/ ") }
    withStyle(inner) { append("/") }
    append("    ")
    withStyle(runeFrame) { append("/^\\") }
    append("    ")
    withStyle(inner) { append("\\") }
    withStyle(outer) { append(" \\") }
    append("      \n")

    // Line 4 (29 chars)
    append("     ")
    withStyle(outer) { append("| ") }
    withStyle(inner) { append("|") }
    append("   ")
    withStyle(aura) { append(".") }
    withStyle(runeFrame) { append("< ") }
    withStyle(runeCore) { append("*") }
    withStyle(runeFrame) { append(" >") }
    withStyle(aura) { append(".") }
    append("   ")
    withStyle(inner) { append("|") }
    withStyle(outer) { append(" |") }
    append("     \n")

    // Line 5 (29 chars)
    append("     ")
    withStyle(outer) { append("| ") }
    withStyle(inner) { append("|") }
    append("     ")
    withStyle(runeFrame) { append("\\_/") }
    append("     ")
    withStyle(inner) { append("|") }
    withStyle(outer) { append(" |") }
    append("     \n")

    // Line 6 (29 chars)
    append("    ")
    withStyle(outer) { append("/| ") }
    withStyle(inner) { append("|") }
    append("   ")
    withStyle(aura) { append("..:::..") }
    append("   ")
    withStyle(inner) { append("|") }
    withStyle(outer) { append(" |\\") }
    append("    \n")

    // Line 7 (29 chars)
    append("  ")
    withStyle(outer) { append("_/_|_|____") }
    withStyle(aura) { append("'==='") }
    withStyle(outer) { append("____|_|_\\_") }
    append("  ")
  }
}
