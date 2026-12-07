package com.example.carinterface.device

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/**
 * O Android só deixa um app ler e controlar o que outro app está tocando
 * (Spotify, YouTube Music, Deezer...) se ele tiver "acesso às notificações".
 * Além disso, lemos só a notificação de ligação, para mostrar o nome de quem está ligando.
 * Nenhuma outra notificação é lida ou guardada.
 */
class MediaListener : NotificationListenerService() {

    companion object {
        /** chamado com o nome de quem liga (o painel registra isso enquanto está aberto) */
        @Volatile var onCaller: ((String) -> Unit)? = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val n = sbn?.notification ?: return
        if (n.category != Notification.CATEGORY_CALL) return
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        if (title.isNotEmpty()) onCaller?.invoke(title)
    }
}
