package com.lorrey.proteinguardian;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.RemoteViews;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.time.LocalDate;
import java.util.UUID;

public final class TimerNotice extends Service {
    static final String OPEN_TIMER = "com.lorrey.proteinguardian.OPEN_TIMER";
    private static final String CHANNEL = "active_training_timer";
    private static final String LEGACY_CHANNEL = "training_timer";
    private static final String PAUSE = "pause";
    private static final String RESUME = "resume";
    private static final String END = "end";
    private static final int ID = 204;
    private static final long PROMOTED_REFRESH_MS = 1100L;
    // Public EXTRA_REQUEST_PROMOTED_ONGOING, used directly because the project still compiles with API 35.
    private static final String REQUEST_PROMOTED = "android.requestPromotedOngoing";

    private final Handler liveUpdates = new Handler(Looper.getMainLooper());
    private Bitmap timerIcon;

    static void show(Context context) {
        ContextCompat.startForegroundService(context, new Intent(context, TimerNotice.class));
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        liveUpdates.removeCallbacksAndMessages(null);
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
        String channel = timerChannel();
        NotificationManager manager = getSystemService(NotificationManager.class);
        int promotedFlag = timer.state == SessionTimer.State.REVIEW ? 0 : promotedFlag(manager);
        startForeground(ID, notification(timer, now, channel, promotedFlag != 0));
        if (promotedFlag != 0) {
            scheduleLiveUpdate(manager, timer, channel, promotedFlag);
        }
        if (changed) {
            model.draft();
            model.changed();
        }
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        liveUpdates.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private static int promotedFlag(NotificationManager manager) {
        if (Build.VERSION.SDK_INT < 36 || manager == null) return 0;
        try {
            Object allowed = NotificationManager.class.getMethod("canPostPromotedNotifications").invoke(manager);
            return Boolean.TRUE.equals(allowed) ? Notification.class.getField("FLAG_PROMOTED_ONGOING").getInt(null) : 0;
        } catch (ReflectiveOperationException | SecurityException ignored) {
            return 0;
        }
    }

    private void scheduleLiveUpdate(NotificationManager manager, SessionTimer timer, String channel, int flag) {
        liveUpdates.postDelayed(() -> {
            for (StatusBarNotification active : manager.getActiveNotifications()) {
                if (active.getId() != ID) continue;
                long now = SystemClock.elapsedRealtime();
                if ((active.getNotification().flags & flag) == 0) {
                    manager.notify(ID, notification(timer, now, channel, false));
                } else if (timer.state == SessionTimer.State.RUNNING) {
                    manager.notify(ID, notification(timer, now, channel, true));
                    scheduleLiveUpdate(manager, timer, channel, flag);
                }
                return;
            }
        }, PROMOTED_REFRESH_MS);
    }

    private String timerChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = getSystemService(NotificationManager.class);
            if (manager.getNotificationChannel(CHANNEL) != null) return CHANNEL;
            NotificationChannel old = manager.getNotificationChannel(LEGACY_CHANNEL);
            if (old != null && old.getImportance() == NotificationManager.IMPORTANCE_NONE) return LEGACY_CHANNEL;
            // An existing channel's importance can only be changed in system settings.
            NotificationChannel channel = new NotificationChannel(CHANNEL, "进行中的训练计时",
                    NotificationManager.IMPORTANCE_DEFAULT);
            channel.setSound(null, null);
            channel.enableVibration(false);
            manager.createNotificationChannel(channel);
        }
        return CHANNEL;
    }

    private Notification notification(SessionTimer timer, long now, String channel, boolean promoted) {
        Intent target = new Intent(this, MainActivity.class).setAction(OPEN_TIMER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent screen = PendingIntent.getActivity(this, 10, target, PendingIntent.FLAG_IMMUTABLE);
        boolean running = timer.state == SessionTimer.State.RUNNING;
        boolean done = timer.state == SessionTimer.State.REVIEW;
        long elapsed = running ? timer.segment(now) : timer.lastSegment;
        long total = timer.total + (running ? elapsed : 0);
        String status = running ? "训练正在进行中" : done ? "训练结束，待确认" : "训练已暂停";
        String islandStatus = running ? "计时中" : done ? "待确认" : "已暂停";
        NotificationCompat.Builder builder = GuardianNotices.standard(this, channel, "训练计时")
                .setPriority(NotificationCompat.PRIORITY_DEFAULT).setCategory(NotificationCompat.CATEGORY_STATUS)
                .setColor(ContextCompat.getColor(this, R.color.timer_notification_accent))
                .setContentTitle(status)
                .setContentIntent(screen).setOngoing(true).setOnlyAlertOnce(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        if (!promoted) builder.setGroup(CHANNEL);
        String time = MainActivity.time(elapsed);
        String totalValue = MainActivity.time(total);
        String totalTime = getString(R.string.timer_notification_total, totalValue);
        if (done) {
            Notification notification = builder.setShowWhen(false)
                    .setContentText(totalTime + " · 点击确认记录").build();
            XiaomiIsland.extend(this, notification, islandStatus, 0, null, null, null);
            return notification;
        }

        long totalStart = System.currentTimeMillis() - total;
        String header = getString(running ? R.string.timer_notification_running : R.string.timer_notification_paused);
        builder.setShowWhen(running).setUsesChronometer(running).setWhen(totalStart)
                .setSubText(running ? header : header + " · " + totalValue)
                .setPublicVersion(lockScreenPreview(channel, screen, running, status, totalStart));
        int icon = running ? R.drawable.ic_pause : R.drawable.ic_play;
        String label = getString(running ? R.string.timer_notification_pause : R.string.timer_notification_resume);
        PendingIntent toggle = running ? operation(PAUSE, 11) : operation(RESUME, 12);
        PendingIntent end = operation(END, 13);
        if (promoted) {
            // Live Updates must use the system template to stay in the main notification list.
            builder.getExtras().putBoolean(REQUEST_PROMOTED, true);
            SpannableString segment = new SpannableString(time);
            segment.setSpan(new StyleSpan(Typeface.BOLD), 0, segment.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return builder.setContentTitle(segment)
                    .addAction(icon, label, toggle)
                    .addAction(R.drawable.ic_stop, getString(R.string.timer_notification_finish), end)
                    .addAction(R.drawable.ic_open_timer, getString(R.string.timer_notification_open), screen)
                    .build();
        }

        RemoteViews compact = new RemoteViews(getPackageName(), R.layout.notification_timer);
        bindSegment(compact, running, now - elapsed, time);
        compact.setChronometer(R.id.timer_notification_total_clock, now - total,
                getString(R.string.timer_notification_total, "%s"), running);
        compact.setViewVisibility(R.id.timer_notification_total_clock, running ? View.VISIBLE : View.GONE);
        compact.setTextViewText(R.id.timer_notification_total, totalTime);
        compact.setViewVisibility(R.id.timer_notification_total, running ? View.GONE : View.VISIBLE);
        compact.setImageViewResource(R.id.timer_notification_toggle, icon);
        compact.setContentDescription(R.id.timer_notification_toggle, label + "计时");
        compact.setOnClickPendingIntent(R.id.timer_notification_toggle, toggle);
        compact.setOnClickPendingIntent(R.id.timer_notification_end, end);

        RemoteViews expanded = new RemoteViews(getPackageName(), R.layout.notification_timer_expanded);
        expanded.setImageViewBitmap(R.id.timer_expanded_icon, timerIcon());
        bindSegment(expanded, running, now - elapsed, time);
        expanded.setTextViewText(R.id.timer_expanded_status, getString(R.string.timer_expanded_status, header));
        String timerFormat = getString(R.string.timer_expanded_time, "%s");
        expanded.setChronometer(R.id.timer_expanded_total_clock, now - total, timerFormat, running);
        expanded.setViewVisibility(R.id.timer_expanded_total_clock, running ? View.VISIBLE : View.GONE);
        expanded.setTextViewText(R.id.timer_expanded_total, getString(R.string.timer_expanded_time, totalValue));
        expanded.setViewVisibility(R.id.timer_expanded_total, running ? View.GONE : View.VISIBLE);
        expanded.setTextViewText(R.id.timer_expanded_toggle, label);
        expanded.setTextViewCompoundDrawablesRelative(R.id.timer_expanded_toggle, icon, 0, 0, 0);
        expanded.setOnClickPendingIntent(R.id.timer_expanded_toggle, toggle);
        expanded.setOnClickPendingIntent(R.id.timer_expanded_end, end);
        expanded.setOnClickPendingIntent(R.id.timer_expanded_open, screen);
        builder.setContentText(time)
                .setStyle(new NotificationCompat.DecoratedCustomViewStyle())
                .setCustomContentView(compact).setCustomBigContentView(expanded);
        Notification notification = builder.build();
        XiaomiIsland.extend(this, notification, islandStatus, icon, label, toggle, end);
        return notification;
    }

    private static void bindSegment(RemoteViews views, boolean running, long base, String time) {
        views.setChronometer(R.id.timer_notification_clock, base, null, running);
        views.setViewVisibility(R.id.timer_notification_clock, running ? View.VISIBLE : View.GONE);
        views.setTextViewText(R.id.timer_notification_elapsed, time);
        views.setViewVisibility(R.id.timer_notification_elapsed, running ? View.GONE : View.VISIBLE);
    }

    private Bitmap timerIcon() {
        if (timerIcon == null) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = 8;
            timerIcon = BitmapFactory.decodeResource(getResources(), R.drawable.guardian_v2_logo_art, options);
        }
        return timerIcon;
    }

    private Notification lockScreenPreview(String channel, PendingIntent screen, boolean running,
                                           String status, long totalStart) {
        return new NotificationCompat.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_guardian_v2_notification)
                .setLargeIcon(timerIcon())
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setOngoing(true)
                .setColor(ContextCompat.getColor(this, R.color.timer_notification_accent))
                .setContentTitle(status)
                .setContentText(getString(running ? R.string.timer_lock_running : R.string.timer_lock_paused))
                .setContentIntent(screen)
                .setWhen(totalStart).setUsesChronometer(running).setShowWhen(running)
                .build();
    }

    private PendingIntent operation(String action, int request) {
        return PendingIntent.getService(this, request, new Intent(this, TimerNotice.class).setAction(action),
                PendingIntent.FLAG_IMMUTABLE);
    }
}
