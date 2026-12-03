package com.lorrey.proteinguardian;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class XiaomiIsland {
    private static final String PICTURE = "miui.focus.pic_training";

    static void extend(Context context, Notification notification, String status, int icon, String label,
                       PendingIntent toggle, PendingIntent end) {
        String business = BuildConfig.XIAOMI_ISLAND_BUSINESS;
        if (business.isEmpty() || !allowed(context)) return;
        try {
            Bundle actions = new Bundle();
            JSONArray actionInfo = new JSONArray();
            boolean finished = toggle == null;
            if (!finished) {
                addAction(context, actions, actionInfo, "miui.focus.action_toggle", icon, label, toggle);
                addAction(context, actions, actionInfo, "miui.focus.action_end", R.drawable.ic_stop, "结束", end);
            }
            Bundle pictures = new Bundle();
            pictures.putParcelable(PICTURE, Icon.createWithResource(context, R.mipmap.ic_guardian_v2));
            JSONObject picture = new JSONObject().put("type", 1).put("pic", PICTURE);
            JSONObject big = new JSONObject().put("imageTextInfoLeft", new JSONObject().put("type", 1)
                    .put("picInfo", picture).put("textInfo", new JSONObject().put("title", status)));
            JSONObject island = new JSONObject().put("islandProperty", 2).put("dismissIsland", finished)
                    .put("bigIslandArea", big)
                    .put("smallIslandArea", new JSONObject().put("picInfo", picture));
            JSONObject fields = new JSONObject().put("protocol", 1).put("business", business)
                    .put("islandFirstFloat", false).put("updatable", true).put("filterWhenNoPermission", false)
                    .put("ticker", "训练计时").put("aodTitle", "训练计时").put("param_island", island)
                    .put("baseInfo", new JSONObject().put("type", 2).put("title", "训练计时").put("content", status))
                    .put("actions", actionInfo);
            notification.extras.putBundle("miui.focus.actions", actions);
            notification.extras.putBundle("miui.focus.pics", pictures);
            notification.extras.putString("miui.focus.param", new JSONObject().put("param_v2", fields).toString());
        } catch (JSONException ignored) {
            // The ordinary timer notification already carries the same controls.
        }
    }

    private static boolean allowed(Context context) {
        if (Settings.System.getInt(context.getContentResolver(), "notification_focus_protocol", 0) < 3) return false;
        Bundle request = new Bundle();
        request.putString("package", context.getPackageName());
        try {
            Bundle result = context.getContentResolver().call(
                    Uri.parse("content://miui.statusbar.notification.public"), "canShowFocus", null, request);
            return result != null && result.getBoolean("canShowFocus", false);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    private static void addAction(Context context, Bundle actions, JSONArray info, String key, int icon,
                                  String title, PendingIntent target) throws JSONException {
        actions.putParcelable(key, new Notification.Action.Builder(Icon.createWithResource(context, icon), title, target).build());
        info.put(new JSONObject().put("action", key));
    }
}
