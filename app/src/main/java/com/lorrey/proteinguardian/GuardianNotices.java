package com.lorrey.proteinguardian;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

final class GuardianNotices {
    static final String OPEN_RECORD = "com.lorrey.proteinguardian.OPEN_RECORD";
    static final String OPEN_EXPORT = "com.lorrey.proteinguardian.OPEN_EXPORT";
    static final String RECORD_ID = "record_id";
    private static final String TRAINING_RESULT = "training_result";
    private static final String EXPORT_RESULT = "export_result";
    private static final int ACCENT = 0xff7252e5;

    static NotificationCompat.Builder standard(Context context, String channel, String publicTitle) {
        return new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_guardian_v2_notification)
                .setColor(ACCENT)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(new NotificationCompat.Builder(context, channel)
                        .setSmallIcon(R.drawable.ic_guardian_v2_notification)
                        .setContentTitle(publicTitle).setVisibility(NotificationCompat.VISIBILITY_PUBLIC).build());
    }

    static void trainingSaved(Context context, LogRecord record) {
        Intent intent = activity(context, OPEN_RECORD).putExtra(RECORD_ID, record.id());
        post(context, TRAINING_RESULT, "训练结果", 205, "训练已完成",
                "本次时长 " + MainActivity.time(record.total()) + " · 已保存到本机",
                "记录已保存", "查看记录", R.drawable.ic_check, target(context, 21, intent));
    }

    static void exportSaved(Context context, Uri file, String name) {
        Intent view = new Intent(Intent.ACTION_VIEW).setDataAndType(file, ExportFiles.MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        view.setClipData(ClipData.newRawUri(name, file));
        Intent chooser = Intent.createChooser(view, "打开导出的记录");
        post(context, EXPORT_RESULT, "导出结果", 206, "记录导出成功",
                "已生成 Excel 文件（" + name + "）", "导出完成", "打开文件", R.drawable.ic_download,
                target(context, 22, chooser));
    }

    static void exportFailed(Context context) {
        post(context, EXPORT_RESULT, "导出结果", 206, "记录导出失败",
                "文件未保存，请重试。", "导出未完成", "重试导出", R.drawable.ic_download,
                target(context, 23, activity(context, OPEN_EXPORT)));
    }

    private static void post(Context context, String channel, String channelName, int id, String title, String text,
                             String publicTitle, String action, int icon, PendingIntent target) {
        if (Build.VERSION.SDK_INT >= 33
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                   != PackageManager.PERMISSION_GRANTED) return;
        NotificationManagerCompat manager = NotificationManagerCompat.from(context);
        if (!manager.areNotificationsEnabled()) return;
        if (Build.VERSION.SDK_INT >= 26) {
            context.getSystemService(NotificationManager.class).createNotificationChannel(
                    new NotificationChannel(channel, channelName, NotificationManager.IMPORTANCE_LOW));
        }
        try {
            manager.notify(id, standard(context, channel, publicTitle)
                    .setContentTitle(title).setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setContentIntent(target).setAutoCancel(true).setOnlyAlertOnce(true)
                    .addAction(icon, action, target).build());
        } catch (SecurityException ignored) {
            // Notification permission can be revoked while the record or file is being saved.
        }
    }

    private static Intent activity(Context context, String action) {
        return new Intent(context, MainActivity.class).setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    private static PendingIntent target(Context context, int id, Intent intent) {
        return PendingIntent.getActivity(context, id, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
