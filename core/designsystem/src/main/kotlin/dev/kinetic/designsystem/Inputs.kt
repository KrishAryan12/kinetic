package dev.kinetic.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Selectable pill (tags, quick choices). Selected = tinted fill + full-strength text. */
@Composable
fun SelectChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Kinetic.colors.recovery) {
    val c = Kinetic.colors
    val bg by animateColorAsState(if (selected) color.copy(alpha = 0.13f) else c.surface, tween(Motion.FAST), label = "chipBg")
    val edge by animateColorAsState(if (selected) color.copy(alpha = 0.6f) else c.lineStrong, tween(Motion.FAST), label = "chipEdge")
    val ink by animateColorAsState(if (selected) c.text else c.textDim, tween(Motion.FAST), label = "chipInk")
    Box(
        modifier.heightIn(min = 40.dp).pressable(onClick, text, scale = 0.94f, role = Role.Checkbox).clip(Radius.pill).background(bg).border(1.dp, edge, Radius.pill)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = KineticType.label, color = ink) }
}

/** Rounded text field in the card style. */
@Composable
fun SoftField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier, number: Boolean = false, singleLine: Boolean = true) {
    val c = Kinetic.colors
    val source = androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val edge by animateColorAsState(if (focused) c.accent.copy(alpha = 0.7f) else c.lineStrong, tween(Motion.FAST), label = "fieldEdge")
    BasicTextField(
        value, onChange, modifier.fillMaxWidth(), singleLine = singleLine, interactionSource = source,
        textStyle = KineticType.body.copy(color = c.text), cursorBrush = SolidColor(c.accent),
        keyboardOptions = if (number) KeyboardOptions(keyboardType = KeyboardType.Decimal) else KeyboardOptions.Default,
        decorationBox = { inner ->
            Box(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(Radius.tile).background(c.surface).border(1.dp, edge, Radius.tile).padding(horizontal = 16.dp, vertical = 15.dp)) {
                if (value.isEmpty()) Text(placeholder, style = KineticType.body, color = c.textFaint)
                inner()
            }
        },
    )
}

@Composable
fun SoftSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    val c = Kinetic.colors
    Switch(checked, onChange, modifier, colors = SwitchDefaults.colors(
        checkedThumbColor = Color(0xFF1A1610), checkedTrackColor = c.accent, checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = c.textDim, uncheckedTrackColor = c.surfaceHigh, uncheckedBorderColor = c.lineStrong,
    ))
}
