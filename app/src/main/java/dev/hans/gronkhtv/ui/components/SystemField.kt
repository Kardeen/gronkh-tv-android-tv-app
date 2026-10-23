package dev.hans.gronkhtv.ui.components

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import dev.hans.gronkhtv.ui.theme.GronkhGreen

// Oeffnet/versteckt das System-Keyboard (Gboard TV bzw. Fire TV-Keyboard) -
// ueber den Compose-Controller und zusaetzlich ueber den klassischen
// InputMethodManager, weil TV-Devices da abweichend reagieren. runCatching,
// weil das Fenster-Token bei nicht-angehaengtem View fehlen kann.
fun showIme(view: View, controller: SoftwareKeyboardController?) {
    controller?.show()
    runCatching {
        (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
    }
}

fun hideIme(view: View, controller: SoftwareKeyboardController?) {
    controller?.hide()
    runCatching {
        (view.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager)
            ?.hideSoftInputFromWindow(view.windowToken, 0)
    }
}

/**
 * System-Tastatur-Feld: echtes Textfeld (BasicTextField) im gewohnten
 * Feld-Design. Das IME (auf TV-Devices das TV-Keyboard) oeffnet sich bei
 * Fokus oder D-Pad-CENTER auf dem Feld; BACK schliesst es wieder. D-Pad-UP/
 * DOWN wechselt - wenn ueber onNavNext/onNavPrevious angebunden - das Feld,
 * sonst gehen die Tasten an den normalen Fokus-Suchlauf (z. B. Ergebnisse
 * unter dem Suchfeld). LEFT/RIGHT bleibt im Feld (Cursor). Der Fokus
 * sitzt auf dem BasicTextField, das Rand-Design reagiert ueber onFocusChanged.
 */
@Composable
fun SystemField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    maxLen: Int,
    passwordType: Boolean,
    showPlain: Boolean,
    keyboardOptions: KeyboardOptions,
    isActive: Boolean,
    focusRequester: FocusRequester? = null,
    onActivate: () -> Unit,
    onImeAction: (() -> Unit)? = null,
    onNavPrevious: (() -> Unit)? = null,
    onNavNext: (() -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    val box = Modifier
        .fillMaxWidth()
        .heightIn(min = 44.dp)
        .clip(RoundedCornerShape(8.dp))
        .background(MaterialTheme.colorScheme.surface)
        .border(
            width = if (isActive || focused) 2.dp else 1.dp,
            color = when {
                isActive -> GronkhGreen
                focused -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            },
            shape = RoundedCornerShape(8.dp),
        )
        .onPreviewKeyEvent { event ->
            // Tunnelnd vor dem Textfeld abfangen: DOWN/UP navigiert die Feld-Kette
            // (BasicTextField wuerde die Tasten fuer den Cursor futtern), CENTER
            // oeffnet das System-Keyboard. Alles andere (LEFT/RIGHT/BACK/Del) bleibt
            // beim Feld bzw. beim IME.
            when {
                event.type == KeyEventType.KeyDown && event.key == Key.DirectionDown && onNavNext != null -> {
                    onNavNext.invoke()
                    true
                }
                event.type == KeyEventType.KeyDown && event.key == Key.DirectionUp && onNavPrevious != null -> {
                    onNavPrevious.invoke()
                    true
                }
                event.type == KeyEventType.KeyUp && event.key == Key.DirectionCenter -> {
                    showIme(view, keyboard)
                    true
                }
                else -> false
            }
        }

    Box(
        modifier = box,
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = { if (it.length <= maxLen) onValueChange(it) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium
                    .copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(GronkhGreen),
                keyboardOptions = keyboardOptions,
                keyboardActions = onImeAction?.let { action ->
                    KeyboardActions(
                        onDone = { action() },
                        onGo = { action() },
                        onNext = { action() },
                        onSearch = { action() },
                    )
                } ?: KeyboardActions.Default,
                visualTransformation = if (passwordType && !showPlain) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { state ->
                        focused = state.isFocused
                        if (state.isFocused) {
                            onActivate()
                            showIme(view, keyboard)
                        }
                    },
            )
        }
    }
}
