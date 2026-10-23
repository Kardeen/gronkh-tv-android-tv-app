package dev.hans.gronkhtv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.OutlinedButton
import androidx.tv.material3.Text
import dev.hans.gronkhtv.data.api.GronkhApi
import dev.hans.gronkhtv.data.api.LoginResult
import dev.hans.gronkhtv.data.model.Channel
import dev.hans.gronkhtv.ui.components.SystemField
import dev.hans.gronkhtv.ui.components.hideIme
import dev.hans.gronkhtv.ui.theme.GronkhGreen

private val KEYBOARD_ROWS = listOf(
    listOf("A", "B", "C", "D", "E", "F", "G"),
    listOf("H", "I", "J", "K", "L", "M", "N"),
    listOf("O", "P", "Q", "R", "S", "T", "U"),
    listOf("V", "W", "X", "Y", "Z", "␣", "?"),
    listOf("0", "1", "2", "3", "4", "5", "6"),
    listOf("7", "8", "9", "@", ".", "-", "_"),
    listOf("⇧", "ä", "ö", "ü", "!", "%", "⌫"),
)

private const val MAX_EMAIL = 255
private const val MAX_PASSWORD = 128
private const val MAX_2FA = 12

/**
 * Anmeldung E-Mail+Passwort komplett per D-Pad: Die Felder sind echte
 * Textfelder - die System-Tastatur (Gboard TV auf Android TV, TV-Keyboard auf
 * Fire TV) oeffnet sich bei Fokus/CENTER auf ein Feld und wird per D-Pad
 * bedient; BACK schliesst sie. Eigenes 42-dp-On-Screen-Keyboard (feste
 * Klick-Zielgroessen wie beim Suchkeyboard) bleibt als Fallback: per Schalter
 * unterhalb der Felder ein-/ausblendbar, per Default zugeklappt. Das Backend
 * meldet HTTP 202, wenn ein Zwei-Faktor-Code benoetigt wird - dann erscheint
 * das Code-Feld und die Eingabe wiederholt sich mit dem Code.
 */
@Composable
fun LoginScreen(onLoggedIn: (Channel) -> Unit, onCancel: () -> Unit) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var twoFactorCode by rememberSaveable { mutableStateOf("") }
    var needsTwoFactor by rememberSaveable { mutableStateOf(false) }
    var shifted by rememberSaveable { mutableStateOf(false) }
    var showPassword by rememberSaveable { mutableStateOf(false) }
    var activeField by rememberSaveable { mutableStateOf(0) } // 0=E-Mail, 1=Passwort, 2=2FA
    var busy by rememberSaveable { mutableStateOf(false) }
    var errorText by rememberSaveable { mutableStateOf<String?>(null) }
    var submitTick by remember { mutableStateOf(0) }
    var useCustomKeyboard by rememberSaveable { mutableStateOf(false) } // System-Tastatur primaer, eigenes nur auf Zuruf
    val emailFocus = remember { FocusRequester() }
    val passwordFocus = remember { FocusRequester() }
    val twoFaFocus = remember { FocusRequester() }
    val toggleFocus = remember { FocusRequester() }
    val keyboardManager = LocalSoftwareKeyboardController.current
    val view = LocalView.current

    // System-Felder fressen D-Pad-UP/DOWN fuer den Cursor - deswegen navigate wir
    // die Feld-Kette hier manuell (tunnelnd in SystemField abgegriffen). Damit
    // bleibt die Bedienung wie gewohnt: Feld -> Nachbarfeld -> Umschalter.
    fun focusField(index: Int) {
        when (index) {
            0 -> emailFocus.requestFocus()
            1 -> passwordFocus.requestFocus()
            else -> twoFaFocus.requestFocus()
        }
    }

    LaunchedEffect(submitTick) {
        if (submitTick == 0 || busy) return@LaunchedEffect
        val trimmedEmail = email.trim()
        if (trimmedEmail.isEmpty() || password.isEmpty()) {
            errorText = "Bitte E-Mail und Passwort eingeben."
            return@LaunchedEffect
        }
        busy = true
        errorText = null
        val outcome = GronkhApi.login(trimmedEmail, password, twoFactorCode.takeIf { it.isNotBlank() })
        busy = false
        when (outcome) {
            is LoginResult.Success -> onLoggedIn(outcome.user)
            is LoginResult.NeedCode -> {
                needsTwoFactor = true
                activeField = 2
                errorText = "Zwei-Faktor-Code noetig - bitte Code eintippen und erneut Anmelden."
            }
            is LoginResult.Rejected -> when (outcome.code) {
                429 -> errorText = "Zu viele Versuche - bitte 5 Sekunden warten und erneut probieren."
                419 -> errorText = "Sicherheitscheck fehlgeschlagen (419) - bitte erneut probieren."
                400, 401 -> errorText = "Zugangsdaten nicht korrekt."
                422 -> errorText = "Eingaben pruefen - gueltige E-Mail und Passwort angeben."
                0 -> errorText = "Login-Vorbereitung fehlgeschlagen - bitte erneut probieren."
                else -> errorText = "Login abgelehnt (HTTP ${outcome.code})."
            }
            is LoginResult.Error -> errorText = outcome.message
        }
    }

    LaunchedEffect(Unit) { runCatching { emailFocus.requestFocus() } }

    fun onKeyChar(keyChar: String) {
        fun currentValue(): String = when (activeField) {
            1 -> password
            2 -> twoFactorCode
            else -> email
        }
        fun setValue(value: String) {
            when (activeField) {
                1 -> password = value
                2 -> twoFactorCode = value
                else -> email = value
            }
        }
        val maxLength = when (activeField) {
            1 -> MAX_PASSWORD
            2 -> MAX_2FA
            else -> MAX_EMAIL
        }
        val current = currentValue()
        when (keyChar) {
            "⌫" -> if (current.isNotEmpty()) setValue(current.dropLast(1))
            "␣" -> if (current.length < maxLength) setValue(current + " ")
            "⇧" -> shifted = !shifted
            else -> {
                val isLetter = keyChar.length == 1 && keyChar[0].isLetter()
                val ch = when {
                    isLetter && shifted -> keyChar.uppercase()
                    isLetter -> keyChar.lowercase()
                    else -> keyChar
                }
                if (current.length < maxLength) {
                    setValue(current + ch)
                    if (isLetter && shifted) shifted = false // Shift wie auf echten Tastaturen nach einem grossen Buchstaben zurueckgesetzt
                }
            }
        }
    }

    Row(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .width(430.dp)
                .fillMaxSize()
                .padding(start = 24.dp, top = 24.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "Anmelden",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (!useCustomKeyboard) {
                SystemField(
                    label = "E-Mail",
                    value = email,
                    onValueChange = { email = it },
                    placeholder = "per D-Pad tippen",
                    maxLen = MAX_EMAIL,
                    passwordType = false,
                    showPlain = false,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    isActive = activeField == 0,
                    focusRequester = emailFocus,
                    onActivate = { activeField = 0 },
                    onNavPrevious = null,
                    onNavNext = { focusField(1) },
                )
                SystemField(
                    label = if (showPassword) "Passwort (sichtbar)" else "Passwort",
                    value = password,
                    onValueChange = { password = it },
                    placeholder = "per D-Pad tippen",
                    maxLen = MAX_PASSWORD,
                    passwordType = true,
                    showPlain = showPassword,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    isActive = activeField == 1,
                    focusRequester = passwordFocus,
                    onActivate = { activeField = 1 },
                    onNavPrevious = { focusField(0) },
                    onNavNext = { if (needsTwoFactor) focusField(2) else toggleFocus.requestFocus() },
                )
                if (needsTwoFactor) {
                    SystemField(
                        label = "Zwei-Faktor-Code",
                        value = twoFactorCode,
                        onValueChange = { twoFactorCode = it },
                        placeholder = "Code von der App",
                        maxLen = MAX_2FA,
                        passwordType = false,
                        showPlain = false,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text, imeAction = ImeAction.Done),
                        isActive = activeField == 2,
                        focusRequester = twoFaFocus,
                        onActivate = { activeField = 2 },
                        onNavPrevious = { focusField(1) },
                        onNavNext = { toggleFocus.requestFocus() },
                    )
                }
            } else {
                FieldBox(
                    label = "E-Mail",
                    value = email,
                    placeholder = "per D-Pad tippen",
                    isActive = activeField == 0,
                    onClick = { activeField = 0 },
                    focusRequester = emailFocus,
                )
                FieldBox(
                    label = if (showPassword) "Passwort (sichtbar)" else "Passwort",
                    value = if (showPassword) password else "•".repeat(password.length),
                    placeholder = "per D-Pad tippen",
                    isActive = activeField == 1,
                    onClick = { activeField = 1 },
                )
                if (needsTwoFactor) {
                    FieldBox(
                        label = "Zwei-Faktor-Code",
                        value = twoFactorCode,
                        placeholder = "Code von der App",
                        isActive = activeField == 2,
                        onClick = { activeField = 2 },
                    )
                }

                KEYBOARD_ROWS.forEach { rowKeys ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowKeys.forEach { keyChar ->
                            OutlinedButton(
                                onClick = { onKeyChar(keyChar) },
                                modifier = Modifier.weight(1f).height(42.dp),
                                contentPadding = PaddingValues(0.dp),
                            ) {
                                Text(
                                    text = keyLabel(keyChar, shifted),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Center,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    if (useCustomKeyboard) {
                        useCustomKeyboard = false
                    } else {
                        useCustomKeyboard = true
                        hideIme(view, keyboardManager)
                    }
                },
                modifier = Modifier.fillMaxWidth().height(40.dp).focusRequester(toggleFocus),
            ) {
                Text(
                    text = if (useCustomKeyboard) "Eigenes Keyboard: an" else "Eigenes Keyboard: aus",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .padding(start = 12.dp, top = 24.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = { submitTick++ },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                enabled = !busy,
            ) {
                Text(
                    text = if (busy) "Anmelden …" else "Anmelden",
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(text = "Abbrechen", style = MaterialTheme.typography.titleSmall)
            }
            OutlinedButton(
                onClick = { showPassword = !showPassword },
                modifier = Modifier.fillMaxWidth().height(48.dp),
            ) {
                Text(
                    text = if (showPassword) "Passwort verbergen" else "Passwort anzeigen",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            errorText?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "E-Mail und Passwort sowie 2FA nach Wahl sind die Zugangsdaten" +
                    " vom gronkh.tv-Konto. Registrierungen selbst laufen dort via" +
                    " Twitch/Discord - hier loggen sich bestehende Accounts ein.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun keyLabel(keyChar: String, shifted: Boolean): String = when (keyChar) {
    "␣" -> "Leer"
    "⌫", "⇧" -> keyChar
    else -> if (keyChar[0].isLetter()) {
        if (shifted) keyChar.uppercase() else keyChar.lowercase()
    } else keyChar
}

@Composable
private fun FieldBox(
    label: String,
    value: String,
    placeholder: String,
    isActive: Boolean,
    onClick: () -> Unit,
    height: Dp = 44.dp,
    focusRequester: FocusRequester? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val base = Modifier
        .fillMaxWidth()
        .height(height)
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
        .clickable(onClick = onClick)
        .onFocusChanged { focused = it.isFocused }
    Box(
        modifier = if (focusRequester != null) base.focusRequester(focusRequester) else base,
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (isActive) GronkhGreen else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value.ifEmpty { placeholder },
                style = MaterialTheme.typography.bodyMedium,
                color = if (value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
