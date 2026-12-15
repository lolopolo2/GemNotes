package com.appnotis.agenda.widget

import android.content.Context
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.appnotis.agenda.R

/**
 * Píldora "Gemini Nano está pensando…" con la estrella de puntos animada.
 * Glance no anima nada por sí solo: la estrella es un ProgressBar indeterminado de RemoteViews
 * cuyos fotogramas (res/drawable/ai_dots_*.xml) los mueve el propio launcher, sin despertar la app.
 */
@Composable
fun AiBadge(ctx: Context, what: String, showLabel: Boolean = true) {
    Row(
        GlanceModifier
            .cornerRadius(20.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .padding(start = 6.dp, end = if (showLabel) 12.dp else 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AndroidRemoteViews(RemoteViews(ctx.packageName, R.layout.widget_ai_loader), GlanceModifier.size(26.dp))
        if (showLabel) {
            Spacer(GlanceModifier.width(6.dp))
        Text(
            what, maxLines = 1,
            style = TextStyle(color = GlanceTheme.colors.onSecondaryContainer, fontSize = 13.sp, fontWeight = FontWeight.Medium),
        )
        }
    }
}
