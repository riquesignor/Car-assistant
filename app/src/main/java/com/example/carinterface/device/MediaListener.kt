package com.example.carinterface.device

import android.service.notification.NotificationListenerService

/**
 * O Android só deixa um app ler e controlar o que outro app está tocando
 * (Spotify, YouTube Music, Deezer...) se ele tiver "acesso às notificações".
 * Este serviço existe só para o usuário conceder esse acesso; não lemos notificações.
 */
class MediaListener : NotificationListenerService()
