package com.maffin.receiptcheck.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.maffin.receiptcheck.banks.BankRegistry
import com.maffin.receiptcheck.core.CheckPipeline
import com.maffin.receiptcheck.data.Prefs
import com.maffin.receiptcheck.data.ReceiptStore
import com.maffin.receiptcheck.model.CheckResult
import com.maffin.receiptcheck.overlay.BubbleService
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { MainScreen() } }
    }
}

@Composable
fun MainScreen() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val store = remember { ReceiptStore(ctx) }
    val scope = rememberCoroutineScope()

    var bankId by remember { mutableStateOf(prefs.bankId) }
    var last4 by remember { mutableStateOf(prefs.last4(bankId)) }
    var auto by remember { mutableStateOf(prefs.autoCheck) }
    var bubble by remember { mutableStateOf(prefs.bubbleOn) }
    var result by remember { mutableStateOf<CheckResult?>(null) }
    var busy by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(store.recent(20)) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            result = CheckPipeline.run(ctx, uri)
            busy = false
            history = store.recent(20)
        }
    }

    fun startBubble() {
        ContextCompat.startForegroundService(ctx, Intent(ctx, BubbleService::class.java))
        prefs.bubbleOn = true
        bubble = true
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { startBubble() }

    fun toggleBubble(on: Boolean) {
        if (!on) {
            ctx.stopService(Intent(ctx, BubbleService::class.java))
            prefs.bubbleOn = false
            bubble = false
            return
        }
        if (!Settings.canDrawOverlays(ctx)) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))
            )
            return // allow "display over other apps", come back, switch it on again
        }
        val perms = if (Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_IMAGES)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        permLauncher.launch(perms)
    }

    val timeFmt = remember {
        SimpleDateFormat("MMM d HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Africa/Addis_Ababa") }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Receipt Check", style = MaterialTheme.typography.headlineMedium)

        Text("Bank")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BankRegistry.all.forEach { b ->
                FilterChip(
                    selected = bankId == b.id,
                    onClick = { bankId = b.id; prefs.bankId = b.id; last4 = prefs.last4(b.id) },
                    label = { Text(b.name + if (b.beta) " (beta)" else "") }
                )
            }
        }

        OutlinedTextField(
            value = last4,
            onValueChange = { v -> last4 = v.filter { it.isDigit() }.take(4); prefs.setLast4(bankId, last4) },
            label = { Text("My account / phone last 4 digits (deposits must go here)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )

        Button(onClick = { picker.launch("image/*") }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
            Text("Pick receipt image")
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(Modifier.padding(4.dp))
                Text("Checking with the bank…")
            }
        }
        result?.let { ResultCard(it) }

        HorizontalDivider()
        Text("Use inside other apps", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Floating bubble (tap to check newest image)", Modifier.weight(1f))
            Switch(checked = bubble, onCheckedChange = { toggleBubble(it) })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Auto-check new images/screenshots", Modifier.weight(1f))
            Switch(checked = auto, onCheckedChange = { auto = it; prefs.autoCheck = it })
        }
        Text("Tip: in Telegram/WhatsApp, long-press an image → Share → Receipt Check.")

        HorizontalDivider()
        Text("History", style = MaterialTheme.typography.titleMedium)
        history.forEach {
            Text("${timeFmt.format(Date(it.checkedAt))}  ${it.status}  ${it.txId ?: "-"}  " +
                "ETB ${it.amount ?: "?"}  ${it.receiver ?: ""}")
        }
    }
}
