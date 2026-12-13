package app.couchmate.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * Whether a TV text field is typing (pass `readOnly = !typing`). Typing stops when the keyboard closes
 * (Back): a hidden keyboard otherwise keeps the field's input connection and swallows every arrow press,
 * so the remote seems dead until Back is pressed once more. OK on the field starts typing again.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberTyping(): MutableState<Boolean> {
    val typing = remember { mutableStateOf(true) }
    val imeVisible = WindowInsets.isImeVisible
    var imeWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (imeVisible) imeWasVisible = true
        else if (imeWasVisible) { imeWasVisible = false; typing.value = false }
    }
    return typing
}

/**
 * Remote keys on a search field: ▲▼ leave it; ◀▶ leave it unless typing (then they move the cursor,
 * though ◀ in an empty field still goes to the menu); OK after the keyboard was closed starts typing again.
 */
internal fun tvFieldKeys(ev: KeyEvent, typing: Boolean, empty: Boolean, focusManager: FocusManager, startTyping: () -> Unit): Boolean {
    if (ev.type != KeyEventType.KeyDown) return false
    val ok = ev.key == Key.DirectionCenter || ev.key == Key.Enter || ev.key == Key.NumPadEnter
    if (ok && !typing) { startTyping(); return true }
    return when (ev.key) {
        Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
        Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
        Key.DirectionLeft -> (!typing || empty) && focusManager.moveFocus(FocusDirection.Left)
        Key.DirectionRight -> !typing && focusManager.moveFocus(FocusDirection.Right)
        else -> false
    }
}
