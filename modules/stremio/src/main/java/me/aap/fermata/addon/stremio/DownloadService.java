package me.aap.fermata.addon.stremio;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;

/**
 * Keeps Stremio downloads running with the screen off and shows their progress.
 */
public final class DownloadService extends Service {
	private static final String CHANNEL = "stremio_downloads";
	private static final int NOTIFICATION_ID = 0x57D1;
	private long lastUpdate;

	@Override
	public int onStartCommand(Intent intent, int flags, int startId) {
		createChannel();
		int type = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
				? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0;
		ServiceCompat.startForeground(this, NOTIFICATION_ID,
				build(getString(R.string.stremio_download_connecting), 0, true), type);
		DownloadManager.get().serviceStarted(this);
		return START_NOT_STICKY;
	}

	void update(DownloadManager.Download d) {
		long now = System.currentTimeMillis();
		if (now - lastUpdate < 1000) return;
		lastUpdate = now;
		String text = PendingDownloadItem.status(this, d);
		NotificationManager nm = getSystemService(NotificationManager.class);
		if (nm != null) {
			nm.notify(NOTIFICATION_ID, build(d.title + " · " + text, d.percent(),
					(d.size <= 0) || (d.state != DownloadManager.State.RUNNING)));
		}
	}

	void finish() {
		ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
		stopSelf();
	}

	private Notification build(String text, int percent, boolean indeterminate) {
		Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
		PendingIntent pi = (launch == null) ? null : PendingIntent.getActivity(this, 0, launch,
				PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
		return new NotificationCompat.Builder(this, CHANNEL)
				.setSmallIcon(me.aap.fermata.R.drawable.stremio)
				.setContentTitle(getString(R.string.stremio_downloads))
				.setContentText(text)
				.setProgress(100, percent, indeterminate)
				.setOnlyAlertOnce(true)
				.setOngoing(true)
				.setSilent(true)
				.setContentIntent(pi)
				.build();
	}

	private void createChannel() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
		NotificationManager nm = getSystemService(NotificationManager.class);
		if ((nm == null) || (nm.getNotificationChannel(CHANNEL) != null)) return;
		nm.createNotificationChannel(new NotificationChannel(CHANNEL,
				getString(R.string.stremio_downloads), NotificationManager.IMPORTANCE_LOW));
	}

	@Nullable
	@Override
	public IBinder onBind(Intent intent) {
		return null;
	}
}
