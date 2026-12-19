package org.syriacplatform.presentation.audio

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.syriacplatform.audio.models.PlaybackStatus
import org.syriacplatform.presentation.components.ListeningPlaybackIcon
import org.syriacplatform.presentation.components.glass.GlassButtonGroup
import org.syriacplatform.presentation.components.glass.GlassSurface

/**
 * Compact visual controller only. The caller owns AudioService and playback state.
 * The seek bar follows the interface layout direction, including tap-to-seek mapping.
 * The hymn screen opts into glassStyle; other screens keep the existing appearance.
 */
@Composable
fun CompactAudioPlayer(
    title: String,
    status: PlaybackStatus,
    positionMs: Long,
    durationMs: Long?,
    intervalStartMs: Long? = null,
    intervalEndMs: Long? = null,
    onTogglePlayback: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    glassStyle: Boolean = false,
    useListeningIcon: Boolean = false
) {
    val start = intervalStartMs ?: 0L
    val end = intervalEndMs ?: durationMs ?: 0L
    val duration = (end - start).coerceAtLeast(0L)
    val position = (positionMs - start).coerceIn(0L, duration)
    val canSeek = duration > 0L &&
        status != PlaybackStatus.Loading &&
        status != PlaybackStatus.Error &&
        status != PlaybackStatus.Idle
    val playing = status == PlaybackStatus.Playing
    val canTogglePlayback = status != PlaybackStatus.Loading && status != PlaybackStatus.Error
    val playerModifier = modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)

    if (glassStyle) {
        // Two floating islands; the gap remains completely transparent.
        Row(
            modifier = playerModifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GlassSurface(Modifier.weight(1f)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                    AudioPlayerTitle(title, Modifier.fillMaxWidth().padding(horizontal = 4.dp))
                    AudioProgress(
                        start = start,
                        duration = duration,
                        position = position,
                        canSeek = canSeek,
                        onSeek = onSeek,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            GlassButtonGroup {
                AudioPlayerControls(playing, canTogglePlayback, onTogglePlayback, onClose, useListeningIcon)
            }
        }
    } else {
        Surface(
            modifier = playerModifier,
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f),
            shadowElevation = 5.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)) {
                AudioPlayerTitle(title, Modifier.fillMaxWidth().padding(horizontal = 6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AudioProgress(
                        start = start,
                        duration = duration,
                        position = position,
                        canSeek = canSeek,
                        onSeek = onSeek,
                        modifier = Modifier.weight(1f)
                    )
                    AudioPlayerControls(playing, canTogglePlayback, onTogglePlayback, onClose, useListeningIcon)
                }
            }
        }
    }
}

@Composable
private fun AudioPlayerTitle(title: String, modifier: Modifier) {
    Text(
        text = title,
        modifier = modifier,
        textAlign = TextAlign.Right,
        style = MaterialTheme.typography.labelSmall
    )
}

@Composable
private fun AudioPlayerControls(
    playing: Boolean,
    canTogglePlayback: Boolean,
    onTogglePlayback: () -> Unit,
    onClose: () -> Unit,
    useListeningIcon: Boolean
) {
    IconButton(enabled = canTogglePlayback, onClick = onTogglePlayback) {
        if (useListeningIcon) ListeningPlaybackIcon(playing)
        else Text(if (playing) "Ⅱ" else "▶", style = MaterialTheme.typography.titleLarge)
    }
    IconButton(onClick = onClose) {
        Text("×", style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun AudioProgress(
    start: Long,
    duration: Long,
    position: Long,
    canSeek: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentOnSeek by rememberUpdatedState(onSeek)

    CompositionLocalProvider(
        LocalLayoutDirection provides if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        Row(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(formatAudioTime(position), style = MaterialTheme.typography.labelSmall)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp)
                    .height(24.dp)
                    .pointerInput(start, duration, canSeek, isRtl) {
                        detectTapGestures { offset ->
                            if (canSeek && size.width > 0) {
                                val fraction = (if (isRtl) 1f - offset.x / size.width else offset.x / size.width)
                                    .coerceIn(0f, 1f)
                                currentOnSeek(start + (fraction * duration).toLong())
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier.fillMaxWidth().height(3.dp)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f), RoundedCornerShape(3.dp))
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier.fillMaxWidth(
                            if (duration > 0L) position.toFloat() / duration else 0f
                        ).height(3.dp)
                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(3.dp))
                    )
                }
            }
            Text(formatAudioTime(duration), style = MaterialTheme.typography.labelSmall)
        }
    }
}

internal fun formatAudioTime(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0L) / 1000L
    val minutes = seconds / 60L
    val remainder = seconds % 60L
    return "$minutes:${remainder.toString().padStart(2, '0')}"
}
