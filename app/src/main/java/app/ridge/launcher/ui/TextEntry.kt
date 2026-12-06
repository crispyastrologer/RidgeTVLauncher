package app.ridge.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.ridge.launcher.data.LauncherSettings

class TextRequest(val label: String, val initial: String, val onDone: (String) -> Unit)

/**
 * Asks for a short piece of text with the TV's on-screen keyboard. Back cancels.
 * The field starts empty with the current text greyed behind it: TV keyboards take a pre-filled word as
 * the one being typed and drop the selection, so typing added to the old text. OK with nothing typed
 * keeps the old text.
 */
@Composable
fun TextEntryDialog(request: TextRequest, onDismiss: () -> Unit) {
    var value by remember(request) {
        mutableStateOf(TextFieldValue(""))
    }
    var fieldFocused by remember { mutableStateOf(false) }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = {
        val text = value.text.trim()
        if (text.isNotEmpty()) request.onDone(text)
        onDismiss()
    }
    LaunchedEffect(request) { runCatching { field.requestFocus() }; keyboard?.show() }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val shape = RoundedCornerShape(36.px)
        Column(
            Modifier
                .width(880.px)
                .clip(shape)
                .background(Color(0xFF141415))
                .border(1.px, Ink.Line, shape)
                .padding(48.px),
            verticalArrangement = Arrangement.spacedBy(24.px),
        ) {
            Mono(request.label, 20, color = Ink.Grey)
            val fieldShape = RoundedCornerShape(24.px)
            BasicTextField(
                value = value,
                onValueChange = { value = it.copy(text = it.text.take(40)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(88.px)
                    .focusRequester(field)
                    .onFocusChanged { fieldFocused = it.isFocused }
                    .clip(fieldShape)
                    .background(Ink.Bg)
                    .border(if (fieldFocused) 4.px else 1.px, if (fieldFocused) Ink.Accent else Ink.Line, fieldShape)
                    .padding(horizontal = 32.px),
                singleLine = true,
                textStyle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 36.tx, color = Ink.Paper),
                cursorBrush = SolidColor(Ink.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty() && request.initial.isNotEmpty()) {
                            BasicText(
                                request.initial,
                                style = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 36.tx, color = Ink.Muted),
                                maxLines = 1,
                            )
                        }
                        inner()
                    }
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.px)) {
                Pill("OK", on = true, onClick = { submit() })
                Pill("Cancel", onClick = onDismiss)
                Spacer(Modifier.weight(1f))
                Mono("Done on the keyboard saves", 15, color = Ink.Muted)
            }
        }
    }
}
