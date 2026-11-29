package app.couchmate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import kotlinx.coroutines.delay
import org.json.JSONObject

/**
 * "input": a text field bound to the view's state – { type: 'input', state: 'q', placeholder, icon, autofocus }.
 * Every change goes into {{state.<state>}}, so a block with data params bound to it loads again (with its delay).
 * Down/Up leave the field; Search on the keyboard moves on to the results.
 */
@Composable
internal fun ViewContext.InputBlock(node: JSONObject, modifier: Modifier) {
    val key = node.optString("state").ifEmpty { "q" }
    val value = text(state[key])
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var focused by remember { mutableStateOf(false) }
    if (node.optBoolean("autofocus")) LaunchedEffect(Unit) { delay(150); runCatching { focus.requestFocus() } }
    Box(
        base(node, modifier, skipPadding = true)
            .background(Palette.Panel, RoundedCornerShape(50))
            .border(2.dp, if (focused) Color.White else Palette.Line, RoundedCornerShape(50))
            .padding(horizontal = 28.dp, vertical = 16.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = { state[key] = it },
            singleLine = true,
            textStyle = TextStyle(color = Palette.Text, fontSize = 22.sp),
            cursorBrush = SolidColor(Palette.Accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide(); focusManager.moveFocus(FocusDirection.Down) }),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (ev.key) {
                        Key.DirectionDown -> focusManager.moveFocus(FocusDirection.Down)
                        Key.DirectionUp -> focusManager.moveFocus(FocusDirection.Up)
                        // Nothing typed: ◀ goes to the menu (otherwise it moves the cursor).
                        Key.DirectionLeft -> value.isEmpty() && focusManager.moveFocus(FocusDirection.Left)
                        else -> false
                    }
                },
            decorationBox = { inner ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (node.has("icon")) {
                        Icon(iconOf(JSONObject().put("name", node.optString("icon"))), contentDescription = null, tint = Palette.Dim, modifier = Modifier.size(26.dp))
                        Spacer(Modifier.width(14.dp))
                    }
                    Box {
                        if (value.isEmpty()) Text(string(node.opt("placeholder")), fontSize = 22.sp, color = Palette.Faint)
                        inner()
                    }
                }
            },
        )
    }
}
