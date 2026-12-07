package com.example.carinterface.data

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract

/** Um compromisso da agenda do celular (Google Agenda sincronizada, inclusive eventos vindos do Gmail). */
data class AgendaEvent(
    val title: String,
    val beginMs: Long,
    val endMs: Long,
    val allDay: Boolean,
    val location: String?,
)

/**
 * Lê os próximos compromissos direto da agenda do Android (precisa da permissão READ_CALENDAR).
 * Não usa chave nem internet: o próprio celular já sincroniza com o Google Agenda.
 */
fun readAgenda(context: Context, days: Int = 14, limit: Int = 12): List<AgendaEvent> {
    val now = System.currentTimeMillis()
    val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
    ContentUris.appendId(builder, now - 3 * 60 * 60_000L) // inclui o que começou há pouco
    ContentUris.appendId(builder, now + days * 24 * 60 * 60_000L)
    val events = mutableListOf<AgendaEvent>()
    context.contentResolver.query(
        builder.build(),
        arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
        ),
        "${CalendarContract.Instances.VISIBLE} = 1",
        null,
        "${CalendarContract.Instances.BEGIN} ASC",
    )?.use { c ->
        while (c.moveToNext() && events.size < limit) {
            val end = c.getLong(2)
            if (end < now) continue // já acabou
            events += AgendaEvent(
                title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "(sem título)",
                beginMs = c.getLong(1),
                endMs = end,
                allDay = c.getInt(3) == 1,
                location = c.getString(4)?.takeIf { it.isNotBlank() },
            )
        }
    }
    return events
}
