package app.studyworkspace.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.studyworkspace.core.model.MasteryState

/*
 * The four markers that recur across the app, each looking and behaving the same
 * everywhere: origin of content, mastery state, source link, and caution label.
 * A colour is never the only signal: every state has a shape and a text label.
 */

fun MasteryState.label(): String = when (this) {
    MasteryState.NEW -> "New"
    MasteryState.CONFUSED -> "Confused"
    MasteryState.PRACTICING -> "Practicing"
    MasteryState.EXPLAINED -> "Explained"
    MasteryState.RETAINED -> "Retained"
}

/** Empty circle, question mark, half-filled circle, single check, double check. */
@Composable
fun MasteryIcon(state: MasteryState, size: Dp = 24.dp, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Canvas(Modifier.size(size).semantics { contentDescription = state.label() }) {
        val w = this.size.width
        val stroke = Stroke(width = w * 0.075f, cap = StrokeCap.Round)
        val r = w * 0.38f
        val c = Offset(w / 2, w / 2)
        fun check(dx: Float) {
            val p = Path().apply {
                moveTo(w * 0.2f + dx, w * 0.52f); lineTo(w * 0.4f + dx, w * 0.72f); lineTo(w * 0.8f + dx, w * 0.3f)
            }
            drawPath(p, color, style = stroke)
        }
        when (state) {
            MasteryState.NEW -> drawCircle(color, r, c, style = stroke)
            MasteryState.CONFUSED -> {
                drawCircle(color, r, c, style = stroke)
                val q = Path().apply {
                    moveTo(w * 0.4f, w * 0.4f)
                    cubicTo(w * 0.4f, w * 0.26f, w * 0.62f, w * 0.26f, w * 0.62f, w * 0.4f)
                    cubicTo(w * 0.62f, w * 0.5f, w * 0.5f, w * 0.5f, w * 0.5f, w * 0.6f)
                }
                drawPath(q, color, style = stroke)
                drawCircle(color, w * 0.04f, Offset(w * 0.5f, w * 0.72f))
            }
            MasteryState.PRACTICING -> {
                drawCircle(color, r, c, style = stroke)
                drawArc(color, -90f, 180f, true, Offset(c.x - r, c.y - r), Size(r * 2, r * 2))
            }
            MasteryState.EXPLAINED -> check(0f)
            MasteryState.RETAINED -> { check(-w * 0.1f); check(w * 0.1f) }
        }
    }
}

@Composable
fun MasteryLabel(state: MasteryState) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        MasteryIcon(state, 20.dp)
        Text(state.label(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * AI output sits in an outlined container with a small "AI" text label and the model's
 * name; never a sparkle or robot icon. Student text carries no marker.
 */
@Composable
fun AiContainer(modelName: String, caption: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "AI",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp),
            )
            Text("$caption · $modelName", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

/** One style of numbered source chip, used in answers, cards, charts and drafts. */
@Composable
fun SourceChip(number: Int, label: String, onClick: () -> Unit) {
    AssistChip(onClick = onClick, label = { Text("$number · $label") })
}

/** Used for three cases only: read from image, lower confidence, no evidence found. */
@Composable
fun CautionLabel(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(Icons.Outlined.Warning, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
