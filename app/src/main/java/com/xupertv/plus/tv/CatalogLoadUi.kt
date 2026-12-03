package com.xupertv.plus.tv

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

@Composable
internal fun CatalogLoadStatus(c: NativeTvController, kind: String) {
    val progress = c.catalogStates[kind]
    val failure = c.catalogFailures[kind]
    if (progress != null || failure != null)
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("catalog-load-status"),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (progress != null) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF548EFF),
                )
                Text(progress, color = Color(0xFFAFBDD4))
            }
            if (failure != null) {
                Text(failure, color = Color(0xFFAFBDD4))
                OutlinedButton(onClick = { c.ensureCatalog(kind, true) }) { Text("Reintentar") }
            }
        }
}
