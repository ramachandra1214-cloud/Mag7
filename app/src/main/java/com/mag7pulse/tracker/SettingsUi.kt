package com.mag7pulse.tracker

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mag7pulse.tracker.alpaca.AlpacaUiState
import com.mag7pulse.tracker.alpaca.CredentialState

@Composable
fun AlpacaSettingsScreen(
    state: AlpacaUiState,
    signalChangeNotifications: Boolean,
    signalHistoryCount: Int,
    onSignalChangeNotificationsChanged: (Boolean) -> Unit,
    onOpenSignalHistory: () -> Unit,
    onSave: (String, String, Boolean) -> Unit,
    onTest: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    SecureScreen()
    BackHandler { onBack() }
    var keyId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var remember by remember { mutableStateOf(state.persistent) }

    Column(
        Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())
            .statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text("‹ Back", color = Green, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp).clickableNoRipple(onBack))
        Spacer(Modifier.height(12.dp))
        Text("Mag Pulse", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("1.6 · Consolidated Market Intelligence", color = Green, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("Alpaca Market Data", color = TextPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("Read-only market data. No trading, orders or account changes.", color = TextSecondary, fontSize = 12.sp)
        Spacer(Modifier.height(14.dp))
        StatusLine(state)
        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = keyId,
            onValueChange = { keyId = it },
            label = { Text("Alpaca Key ID") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = secret,
            onValueChange = { secret = it },
            label = { Text("Alpaca Secret Key") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Remember on this device", color = TextPrimary, fontSize = 13.sp)
                Text(
                    "Encrypted with Android Keystore AES-GCM. Off by default; session-only is safer.",
                    color = TextSecondary, fontSize = 10.sp,
                )
            }
            Switch(checked = remember, onCheckedChange = { remember = it })
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val id = keyId
                    val s = secret
                    secret = ""
                    onSave(id, s, remember)
                },
                enabled = keyId.isNotBlank() && secret.isNotBlank() && !state.verifying,
            ) { Text("Save & Test") }
            TextButton(onClick = onTest, enabled = state.configured && !state.verifying) { Text("Test") }
            TextButton(onClick = onClear, enabled = state.configured) { Text("Forget") }
        }
        if (state.verifying) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(16.dp), color = Green, strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("  Verifying each symbol independently…", color = TextSecondary, fontSize = 11.sp)
            }
        }
        state.message?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = if (state.credentialState == CredentialState.INVALID) Red else TextSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.height(18.dp))
        Text("Signal change monitor", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Notify on daily signal changes", color = TextPrimary, fontSize = 13.sp)
                Text("CALL/PUT/WAIT transitions from fresh, valid data. Local history only.", color = TextSecondary, fontSize = 10.sp)
            }
            Switch(checked = signalChangeNotifications, onCheckedChange = onSignalChangeNotificationsChanged)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("Local history: $signalHistoryCount events", color = TextSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
            TextButton(onClick = onOpenSignalHistory) { Text("VIEW HISTORY") }
        }
        Spacer(Modifier.height(18.dp))
        Text("Verification by symbol", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        if (state.verification.isEmpty()) {
            Text("No verification yet. AAPL alone is never treated as proof for all 11.", color = TextSecondary, fontSize = 11.sp)
        } else {
            state.verification.values.sortedBy { it.symbol }.forEach { v ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text(v.symbol, Modifier.weight(.25f), color = TextPrimary, fontSize = 12.sp)
                    Text(if (v.verified) "IEX bars ${v.bars}" else "unavailable", Modifier.weight(.45f), color = if (v.verified) Green else Yellow, fontSize = 11.sp)
                    Text(v.message, Modifier.weight(.75f), color = TextSecondary, fontSize = 10.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Security: credentials are never placed in source, APK assets, logs or diagnostics. " +
                "Session-only credentials disappear when the app process ends. Keystore persistence is optional. " +
                "A mobile app must use the secret in memory while running, so a rooted/compromised device, debugger, " +
                "malicious keyboard or screen-capture tool can still expose it. Use a paper-only Alpaca key.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            "Alpaca Basic: IEX is partial-market real-time. SIP history is consolidated but delayed at least 15 minutes. " +
                "The two feeds are never silently substituted.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text("About Mag Pulse", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(
            "Mag Pulse 1.6 · package com.mag7pulse.tracker. Informational market research only; " +
                "no options instructions, trade recommendations or guaranteed price levels.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
    }
}

@Composable
private fun StatusLine(state: AlpacaUiState) {
    val color = when (state.credentialState) {
        CredentialState.VALID -> Green
        CredentialState.INVALID, CredentialState.ERROR -> Red
        CredentialState.VALIDATING -> Yellow
        else -> TextSecondary
    }
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(10.dp)).padding(12.dp)) {
        Text("STATUS", color = TextSecondary, fontSize = 9.sp)
        Text(state.credentialState.name.replace('_', ' '), color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        state.keyHint?.let { Text("Key $it", color = TextSecondary, fontSize = 10.sp) }
        Text(state.feedStatus, color = TextSecondary, fontSize = 10.sp)
        if (state.persistent) Text("Stored with Android Keystore", color = TextSecondary, fontSize = 10.sp)
    }
}

@Composable
private fun SecureScreen() {
    val view = LocalView.current
    val context = LocalContext.current
    val activity = context.findActivity()
    DisposableEffect(Unit) {
        view.filterTouchesWhenObscured = true
        activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose {
            view.filterTouchesWhenObscured = false
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier =
    this.padding(2.dp).clickable(
        indication = null,
        interactionSource = MutableInteractionSource(),
        onClick = onClick,
    )


@Composable
fun SignalHistoryScreen(
    events: List<SignalChangeEvent>,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    Column(
        Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())
            .statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text("‹ Back", color = Green, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp).clickableNoRipple(onBack))
        Spacer(Modifier.height(12.dp))
        Text("Signal history", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text("Local only · no brokerage or personal data", color = TextSecondary, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        if (events.isEmpty()) {
            Text("No signal changes recorded yet.", color = TextSecondary, fontSize = 12.sp)
        } else {
            events.forEach { e ->
                Column(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(e.symbol, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text("${e.previous.name} → ${e.current.name}", color = sigColor(e.current), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(fullTime(e.timestampMillis) + " · " + e.provider + " · " + e.quality, color = TextSecondary, fontSize = 9.sp)
                    Text(e.explanation, color = TextSecondary, fontSize = 10.sp, lineHeight = 14.sp)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Divider))
            }
        }
        Spacer(Modifier.height(12.dp))
        TextButton(onClick = onClear) { Text("CLEAR HISTORY") }
        Text(
            "Signal changes are informational only. They are not buy, sell, options or trading instructions.",
            color = TextSecondary, fontSize = 10.sp, lineHeight = 15.sp,
        )
    }
}
