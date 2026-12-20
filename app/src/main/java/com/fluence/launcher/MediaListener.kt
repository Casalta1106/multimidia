package com.fluence.launcher

import android.service.notification.NotificationListenerService

/** Só existe para o Android liberar o acesso às sessões de mídia (Spotify, YouTube). */
class MediaListener : NotificationListenerService()
