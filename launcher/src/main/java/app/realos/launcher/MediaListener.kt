package app.realos.launcher

import android.service.notification.NotificationListenerService

/** Empty on purpose: Android only lets an app with notification access read other apps' media sessions. */
class MediaListener : NotificationListenerService()
