package dev.toyai.yozakura.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Transient notices that slide in from the top of the screen and fade away on
 * their own. Failures that used to live as a red line under the chat list -
 * Bluetooth off, model gone, server unreachable - arrive here instead, so a
 * failure is noticed wherever the user happens to be, not only on one page.
 */
object TopToast {
    data class Item(val id: Long, val text: String, val error: Boolean, val alive: Boolean = true)

    private var nextId = 1L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _items = MutableStateFlow<List<Item>>(emptyList())
    val items: StateFlow<List<Item>> = _items

    /** Show [text]; tinted as a failure when [error], neutral otherwise. */
    fun show(text: String, error: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val item = Item(nextId++, clean, error)
        // Three at most: a flood of failures collapses into the newest ones.
        _items.value = _items.value.takeLast(MAX_VISIBLE - 1) + item
        scope.launch {
            delay(VISIBLE_MS)
            _items.value = _items.value.map { if (it.id == item.id) it.copy(alive = false) else it }
            delay(EXIT_MS)
            _items.value = _items.value.filterNot { it.id == item.id }
        }
    }

    private const val MAX_VISIBLE = 3
    private const val VISIBLE_MS = 3600L
    private const val EXIT_MS = 240L
}

/** Host for the toasts: one top-anchored column, composed above every page. */
@Composable
fun TopToastHost(modifier: Modifier = Modifier) {
    val items by TopToast.items.collectAsState()
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        items.forEach { item ->
            AnimatedVisibility(
                visible = item.alive,
                enter = fadeIn(tween(180)) + slideInVertically(tween(260)) { -it },
                exit = fadeOut(tween(200)) + slideOutVertically(tween(220)) { -it / 2 },
            ) {
                val container = if (item.error) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                }
                val content = if (item.error) {
                    MaterialTheme.colorScheme.onErrorContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
                Text(
                    item.text,
                    color = content,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(10.dp, RoundedCornerShape(14.dp))
                        .background(container, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                )
            }
        }
    }
}