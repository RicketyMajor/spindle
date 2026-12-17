package dev.ricketymajor.spindle.ui.tui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ricketymajor.spindle.R

/** Visual language shared with Bare: black, text, monospace, one amber accent for what's playing. */
object Tui {
    val Background = Color(0xFF000000)
    val Text = Color(0xFFFFFFFF)
    val Secondary = Color(0xFF8A8A8A)
    val Accent = Color(0xFFFFB000)

    private val Mono = FontFamily(
        Font(R.font.jetbrains_mono_regular),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
    )
    val Title = TextStyle(fontFamily = Mono, fontSize = 24.sp, color = Text)
    val Item = TextStyle(fontFamily = Mono, fontSize = 20.sp, color = Text)
    val Small = TextStyle(fontFamily = Mono, fontSize = 14.sp, color = Secondary)
    val Detail = TextStyle(fontFamily = Mono, fontSize = 16.sp, color = Text) // list rows (decision 6)

    val MinTouch = 48.dp
}

/** The navigation path, always on top; [text] comes from `library.breadcrumb()`, already trimmed from the left. */
@Composable
fun Breadcrumb(text: String, modifier: Modifier = Modifier) {
    BasicText(text, modifier, style = Tui.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A list row: `› label`, full-width tap target of at least 48 dp. */
@Composable
fun TuiItem(label: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    Box(
        modifier
            .heightIn(min = Tui.MinTouch)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText("› $label", style = Tui.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Controls are words, not icons: `[label]`. */
@Composable
fun TuiButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, style: TextStyle = Tui.Item) {
    Box(
        modifier.heightIn(min = Tui.MinTouch).clickable(onClick = onClick),
        contentAlignment = Alignment.CenterStart,
    ) {
        BasicText("[$label]", style = style)
    }
}

/** A 16 sp list row: label cut with …, optional right text (a duration), a grey second line; amber when it's playing. */
@Composable
fun TuiRow(
    label: String,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    secondary: String? = null,
    accent: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val style = if (accent) Tui.Detail.copy(color = Tui.Accent) else Tui.Detail
    val tap = if (onClick != null || onLongClick != null) {
        Modifier.combinedClickable(onClick = { onClick?.invoke() }, onLongClick = onLongClick)
    } else Modifier
    Column(
        modifier.fillMaxWidth().heightIn(min = Tui.MinTouch).then(tap),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicText(label, Modifier.weight(1f), style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (trailing != null) BasicText("  $trailing", style = style)
        }
        if (secondary != null) BasicText(secondary, style = Tui.Small, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** `> _` at the bottom. Never focused on its own: the keyboard doesn't open by itself (decision 8). */
@Composable
fun TuiInput(value: String, onValueChange: (String) -> Unit, onEnter: () -> Unit, hint: String? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = Tui.MinTouch), verticalAlignment = Alignment.CenterVertically) {
        BasicText("> ", style = Tui.Item)
        Box(Modifier.weight(1f)) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                textStyle = Tui.Item,
                singleLine = true,
                cursorBrush = SolidColor(Tui.Text),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Go,
                ),
                keyboardActions = KeyboardActions(onGo = { onEnter() }),
            )
            if (value.isEmpty() && hint != null) BasicText(hint, Modifier.align(Alignment.CenterEnd), style = Tui.Small)
        }
    }
}
