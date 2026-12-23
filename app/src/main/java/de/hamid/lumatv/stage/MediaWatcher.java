package de.hamid.lumatv.stage;

import android.service.notification.NotificationListenerService;

/**
 * Exists only so the system lets Juke TV ask which song is playing: reading the media
 * sessions needs an enabled notification listener. No notification is read or stored.
 */
public final class MediaWatcher extends NotificationListenerService {
}
