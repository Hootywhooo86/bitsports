package com.bit128.bitsports

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bit128.bitsports.account.Account128
import com.bit128.bitsports.calendar.BitcalSync
import com.bit128.bitsports.ui.PixelButton
import com.bit128.bitsports.ui.PixelButtonKind
import com.bit128.bitsports.ui.PixelTextField
import kotlinx.coroutines.launch

/** Sign in once with the 128bit account and every game of your NHL teams lands in Bitcal. */
@Composable
internal fun BitcalSettings() {
    val ctx = LocalContext.current
    val account = remember { Account128(ctx) }
    val scope = rememberCoroutineScope()
    // Bumped after anything changes so the status lines re-read what's saved.
    var tick by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    CardBox {
        Column(Modifier.padding(16.dp)) {
            key(tick) {
                if (!account.signedIn) {
                    var email by remember { mutableStateOf("") }
                    var password by remember { mutableStateOf("") }
                    var error by remember { mutableStateOf<String?>(null) }
                    Text("Put every game of your teams in Bitcal: home and away, preseason left out, playoffs added as they're set. Times, TV and final scores keep up on their own.", style = Type.BodySmall, color = Muted)
                    Spacer(Modifier.height(12.dp))
                    Field(email, { email = it }, "Email", KeyboardType.Email, secret = false)
                    Spacer(Modifier.height(8.dp))
                    Field(password, { password = it }, "Password", KeyboardType.Password, secret = true)
                    Spacer(Modifier.height(10.dp))
                    PixelButton(
                        if (busy) "Signing in…" else "Sign in",
                        onClick = {
                            busy = true; error = null
                            scope.launch {
                                try {
                                    account.signIn(email, password)
                                    BitcalSync.setEnabled(ctx, true)
                                    BitcalSync.sync(ctx, force = true) { tick++ ; busy = false }
                                } catch (e: Exception) {
                                    error = e.message ?: "Couldn't sign in"
                                    busy = false
                                }
                                tick++
                            }
                        },
                        enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                        kind = PixelButtonKind.Filled, height = 46.dp, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(error ?: "The same 128bit account as Bitcal and 128bit Play.", style = Type.Caption, color = if (error != null) Live else Dim)
                } else {
                    val on = BitcalSync.enabled(ctx)
                    Text("Signed in as ${account.email ?: "your 128bit account"}", style = Type.Title, color = TextInk)
                    Spacer(Modifier.height(4.dp))
                    Text(status(ctx, busy), style = Type.BodySmall, color = BitcalSync.lastError(ctx)?.let { Live } ?: Muted)
                    Spacer(Modifier.height(6.dp))
                    ToggleRow("Keep my games in Bitcal", on) { BitcalSync.setEnabled(ctx, it); if (it) { busy = true; BitcalSync.sync(ctx, force = true) { busy = false; tick++ } }; tick++ }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Outline("Update now", enabled = on && !busy, Modifier.weight(1f)) {
                            busy = true; BitcalSync.sync(ctx, force = true) { busy = false; tick++ }
                        }
                        Outline("Sign out", enabled = !busy, Modifier.weight(1f)) { account.signOut(); tick++ }
                    }
                    Spacer(Modifier.height(6.dp))
                    PixelButton(
                        "Remove the games from Bitcal", { busy = true; BitcalSync.removeAll(ctx) { busy = false; tick++ } },
                        enabled = !busy, kind = PixelButtonKind.Quiet, textColor = Dim, height = 40.dp,
                    )
                }
            }
        }
    }
}

private fun status(ctx: android.content.Context, busy: Boolean): String {
    if (busy) return "Updating Bitcal…"
    BitcalSync.lastError(ctx)?.let { return "Last update failed: $it" }
    val last = BitcalSync.lastSync(ctx) ?: return "Not updated yet"
    val mins = (System.currentTimeMillis() - last) / 60_000
    val ago = when { mins < 1 -> "just now"; mins < 60 -> "${mins}m ago"; mins < 48 * 60 -> "${mins / 60}h ago"; else -> "${mins / 1440}d ago" }
    return "${BitcalSync.count(ctx)} games in the \"bitsports · NHL\" calendar · updated $ago"
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, secret: Boolean) {
    PixelTextField(
        value = value, onValueChange = onChange, placeholder = label,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun Outline(label: String, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    PixelButton(label, onClick, modifier, enabled = enabled)
}
