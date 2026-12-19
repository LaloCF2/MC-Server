package com.lalocf.cubehost.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.lalocf.cubehost.tools.Notice
import com.lalocf.cubehost.tools.NoticeAction
import com.lalocf.cubehost.tools.NoticeLevel
import com.lalocf.cubehost.ui.theme.Palette

fun noticeColor(l: NoticeLevel): Color = when (l) {
    NoticeLevel.OK -> Palette.Ok
    NoticeLevel.INFO -> Palette.Info
    NoticeLevel.WARN -> Palette.Warn
    NoticeLevel.BAD -> Palette.Bad
}

@Composable
fun NoticeCard(n: Notice, onAction: (NoticeAction) -> Unit, modifier: Modifier = Modifier) {
    val c = noticeColor(n.level)
    GlassCard(modifier.fillMaxWidth(), highlight = c, padding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                when (n.level) {
                    NoticeLevel.OK -> Icons.Rounded.CheckCircle
                    NoticeLevel.INFO -> Icons.Rounded.Info
                    NoticeLevel.WARN -> Icons.Rounded.Warning
                    NoticeLevel.BAD -> Icons.Rounded.Error
                },
                c, 36.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(n.title, style = MaterialTheme.typography.titleSmall)
                Text(n.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (n.action != NoticeAction.NONE && n.actionLabel.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                SoftButton(n.actionLabel, null, { onAction(n.action) }, tint = c)
            }
        }
    }
}

/** Lista animada de avisos: cada aviso entra y sale con una transición suave. */
@Composable
fun NoticeList(notices: List<Notice>, onAction: (NoticeAction) -> Unit, modifier: Modifier = Modifier, emptyText: String? = "Todo en orden: no hay avisos") {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimatedVisibility(notices.isEmpty() && emptyText != null, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            GlassCard(Modifier.fillMaxWidth(), padding = PaddingValues(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.CheckCircle, Palette.Ok, 36.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(emptyText ?: "", style = MaterialTheme.typography.titleSmall)
                }
            }
        }
        notices.forEach { n ->
            key(n.id) {
                NoticeCard(n, onAction, Modifier.enterAnim(0))
            }
        }
    }
}
