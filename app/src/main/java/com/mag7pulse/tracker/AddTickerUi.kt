package com.mag7pulse.tracker

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun AddTickerScreen(
    onAdd: (String) -> String?,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    var symbol by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState())
            .statusBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(
            "‹ Back",
            color = Green,
            fontSize = 14.sp,
            modifier = Modifier.padding(vertical = 4.dp).clickableNoRipple(onBack),
        )
        Spacer(Modifier.height(12.dp))
        Text("Add Ticker", color = TextPrimary, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            "Add a US-listed ticker to your watchlist.",
            color = TextSecondary,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = symbol,
            onValueChange = { value ->
                symbol = value.uppercase(Locale.US)
                error = null
            },
            label = { Text("Ticker symbol") },
            placeholder = { Text("e.g. GLD") },
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters,
                keyboardType = KeyboardType.Ascii,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Red, fontSize = 12.sp)
        }
        Spacer(Modifier.height(14.dp))
        Button(
            onClick = {
                val message = onAdd(symbol)
                if (message == null) onBack() else error = message
            },
            enabled = symbol.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Add")
        }
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Cancel", color = TextSecondary)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Symbols are checked for format and duplicates here, then verified by Stooq/Yahoo " +
                "on the next refresh. If neither provider returns a valid quote, the row remains " +
                "NO DATA and no mock price is created.",
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "The default 11 symbols and all previously added symbols are preserved.",
            color = TextSecondary,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        )
    }
}
