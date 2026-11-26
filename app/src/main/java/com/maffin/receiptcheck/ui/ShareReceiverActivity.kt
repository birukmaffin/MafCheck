package com.maffin.receiptcheck.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maffin.receiptcheck.core.CheckPipeline
import com.maffin.receiptcheck.model.CheckResult
import com.maffin.receiptcheck.model.Status

/** Appears in the Android Share sheet: Telegram/WhatsApp/Gallery -> Share -> Receipt Check. */
class ShareReceiverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri: Uri? = if (Build.VERSION.SDK_INT >= 33)
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)

        setContent {
            MaterialTheme {
                var r by remember { mutableStateOf<CheckResult?>(null) }
                LaunchedEffect(uri) {
                    r = if (uri == null) CheckResult(Status.ERROR, listOf("No image received."))
                    else CheckPipeline.run(this@ShareReceiverActivity, uri)
                }
                val res = r
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (res == null) {
                        CircularProgressIndicator()
                        Text("Checking with the bank…")
                    } else {
                        ResultCard(res)
                        Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("Close") }
                    }
                }
            }
        }
    }
}
