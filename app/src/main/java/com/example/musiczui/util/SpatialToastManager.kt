package com.example.musiczui.util

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicLong

data class SpatialToastEvent(
    val id: Long,
    val message: String,
    val durationMs: Long = 2400L,
    val isError: Boolean = false,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null
)

object SpatialToastManager {
    private val nextId = AtomicLong(1L)
    private val _events = MutableStateFlow<SpatialToastEvent?>(null)
    val events: StateFlow<SpatialToastEvent?> = _events.asStateFlow()

    fun show(
        message: String,
        long: Boolean = false,
        isError: Boolean? = null,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null
    ) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        val lower = clean.lowercase()
        val resolvedError = isError ?: (
            lower.contains("error") ||
                lower.contains("sin conexión") ||
                lower.contains("no hay conexión") ||
                lower.contains("no se puede") ||
                lower.contains("no se pudo") ||
                lower.contains("falló") ||
                lower.contains("inválid")
            )
        val duration = when {
            !actionLabel.isNullOrBlank() && onAction != null -> 4500L
            long -> 3800L
            else -> 2400L
        }
        _events.value = SpatialToastEvent(
            id = nextId.getAndIncrement(),
            message = clean,
            durationMs = duration,
            isError = resolvedError,
            actionLabel = actionLabel,
            onAction = onAction
        )
    }

    fun dismiss(eventId: Long? = null) {
        val current = _events.value ?: return
        if (eventId == null || current.id == eventId) {
            _events.value = null
        }
    }
}
