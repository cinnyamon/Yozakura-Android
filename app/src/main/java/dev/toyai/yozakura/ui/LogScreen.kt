package dev.toyai.yozakura.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.ChevronLeft

/** Full history of dispatched motor commands, reachable from the Room corner. */
@Composable
fun LogScreen(nav: NavHostController, vm: ChatViewModel) {
    val log by vm.motorLog.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        ) {
            IconButton(onClick = { nav.popBackStack() }) {
                Icon(Lucide.ChevronLeft, contentDescription = "Back",
                     tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Commands", style = MaterialTheme.typography.titleLarge,
                 modifier = Modifier.weight(1f))
            if (log.isNotEmpty()) {
                IconButton(onClick = { vm.clearMotorLog() }) {
                    Icon(Lucide.Trash2, contentDescription = "Clear log",
                         tint = MaterialTheme.colorScheme.muted,
                         modifier = Modifier.size(18.dp))
                }
            }
        }

        if (log.isEmpty()) {
            Text("Nothing sent yet.", color = MaterialTheme.colorScheme.muted,
                 fontSize = 13.sp, lineHeight = 18.sp,
                 modifier = Modifier.padding(top = 12.dp))
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(log.asReversed()) { entry ->
                val errorColor = MaterialTheme.colorScheme.error
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                ) {
                    androidx.compose.foundation.Canvas(modifier = Modifier.size(8.dp)) {
                        drawCircle(if (entry.ok) Yozakura.Jade else errorColor)
                    }
                    Spacer(Modifier.size(10.dp))
                    Text(entry.time, color = MaterialTheme.colorScheme.muted,
                         fontSize = 12.sp, lineHeight = 16.sp)
                    Spacer(Modifier.size(12.dp))
                    Text(entry.action,
                         color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                         fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(
                        entry.via,
                        color = if (entry.via == "ble") Yozakura.Jade
                                else MaterialTheme.colorScheme.tertiary,
                        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}