package com.lorrey.proteinguardian;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.SystemClock;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;

public final class TimerNotice extends Service {
    static final String OPEN_TIMER = "com.lorrey.proteinguardian.OPEN_TIMER";
    private static final String CHANNEL = "training_timer";
    private static final String PAUSE = "pause";
    private static final String RESUME = "resume";
    private static final String END = "end";
    private static final int ID = 204;

    static void show(Context context) {
        ContextCompat.startForegroundService(context, new Intent(context, TimerNotice.class));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        GuardianModel model = GuardianModel.shared(getApplication());
        SessionTimer timer = model.timer;
        if (timer == null || timer.state == SessionTimer.State.IDLE) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        long now = SystemClock.elapsedRealtime();
        String action = intent == null ? null : intent.getAction();
        boolean changed = false;
        if (PAUSE.equals(action) && timer.state == SessionTimer.State.RUNNING) {
            timer.pause(now);
            changed = true;
        } else if (RESUME.equals(action) && timer.state == SessionTimer.State.PAUSED) {
            timer.start(now, LocalDate.now().toString(), UUID.randomUUID().toString());
            changed = true;
        } else if (END.equals(action)) {
            changed = timer.finish(now);
        }
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "训练计时", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
        startForeground(ID, notification(timer, now));
        if (changed) {
            model.draft();
            model.changed();
        }
        return START_NOT_STICKY;
    }

    private Notification notification(SessionTimer timer, long now) {
        Intent target = new Intent(this, MainActivity.class).setAction(OPEN_TIMER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent screen = PendingIntent.getActivity(this, 10, target, PendingIntent.FLAG_IMMUTABLE);
        long elapsed = timer.total + timer.segment(now);
        boolean running = timer.state == SessionTimer.State.RUNNING;
        boolean done = timer.state == SessionTimer.State.REVIEW;
        String status = running ? "计时中" : done ? "待确认" : "已暂停";
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_guardian_v2_notification).setContentTitle(status)
                .setContentIntent(screen).setOngoing(true).setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .setPriority(NotificationCompat.PRIORITY_LOW).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(new NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_guardian_v2_notification)
                        .setContentTitle("训练计时").build());
        if (running) {
            builder.setWhen(System.currentTimeMillis() - elapsed).setUsesChronometer(true).setShowWhen(true);
        } else {
            long seconds = elapsed / 1000;
            builder.setShowWhen(false).setContentText(String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60));
        }
        if (!done) {
            int icon = running ? R.drawable.ic_pause : R.drawable.ic_play;
            String label = running ? "暂停" : "继续";
            PendingIntent toggle = running ? operation(PAUSE, 11) : operation(RESUME, 12);
            PendingIntent end = operation(END, 13);
            builder.addAction(icon, label, toggle).addAction(R.drawable.ic_stop, "结束", end);
            Notification notification = builder.build();
            XiaomiIsland.extend(this, notification, status, icon, label, toggle, end);
            return notification;
        }
        Notification notification = builder.build();
        XiaomiIsland.extend(this, notification, status, 0, null, null, null);
        return notification;
    }

    private PendingIntent operation(String action, int request) {
        return PendingIntent.getService(this, request, new Intent(this, TimerNotice.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }
}
