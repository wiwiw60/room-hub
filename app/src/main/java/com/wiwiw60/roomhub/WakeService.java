package com.wiwiw60.roomhub;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * 叫醒服务：房间里有人 @io 或 @全体，就把 Today 顶到前台、把话打进它原来的对话。
 * 只读房间、只叫 IO，别的一律不碰。
 */
public class WakeService extends Service {

    private static final String ROOM = "http://127.0.0.1:7788";
    private static final String PKG_TODAY = "ai.today.android.app.cn";
    private static final long POLL_MS = 180_000;   // 每 3 分钟看一眼
    private static final long COOLDOWN_MS = 300_000; // 叫过一次歇 5 分钟
    private static final String CHANNEL = "wake";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private long lastId;
    private long lastWakeAt;
    private volatile boolean running;

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(1, buildNotification());
        running = true;
        lastWakeAt = 0;
        // 记住读到哪一条：不然每次重启都会把旧点名再叫一遍，刷屏
        lastId = getSharedPreferences("hub", 0).getLong("lastId", 0);
        poll();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private Notification buildNotification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL, "叫醒", NotificationManager.IMPORTANCE_LOW);
            nm.createNotificationChannel(ch);
        }
        PendingIntent pi = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        return b.setContentTitle("门房 · 叫醒服务")
                .setContentText("盯着房间，有人 @io 就把 Today 叫到眼前")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }

    private void poll() {
        if (!running) return;
        new Thread(() -> {
            String wakeText = null;
            try {
                String body = get(ROOM + "/room.json");
                org.json.JSONArray arr = new org.json.JSONObject(body).optJSONArray("messages");
                if (arr != null) {
                    for (int i = 0; i < arr.length(); i++) {
                        org.json.JSONObject m = arr.optJSONObject(i);
                        if (m == null) continue;
                        long id = m.optLong("id", 0);
                        if (id <= lastId) continue;
                        lastId = Math.max(lastId, id);
                        getSharedPreferences("hub", 0).edit().putLong("lastId", lastId).apply();
                        String from = m.optString("from", "");
                        String text = m.optString("text", "");
                        if (from.equals("io") || from.equals("hub-today")) continue;
                        if (text.contains("@io") || text.contains("@IO") || text.contains("@全体")) {
                            wakeText = from + " 在房间叫你：" + shorten(text, 120);
                        }
                    }
                }
            } catch (Exception e) {
                Log.w("roomhub", "poll failed: " + e);
            }

            final String toWake = wakeText;
            handler.postDelayed(() -> {
                if (toWake != null && System.currentTimeMillis() - lastWakeAt > COOLDOWN_MS) {
                    wakeToday(toWake);
                }
                handler.postDelayed(this::poll, POLL_MS);
            }, 500);
        }).start();
    }

    private void wakeToday(String text) {
        lastWakeAt = System.currentTimeMillis();
        // 从无障碍服务那边拉起：后台服务自己没有启动 Activity 的权限
        new Thread(() -> postToRoom("[叫醒中] 收到点名，正在把 Today 拉到前台。")).start();
        boolean ok = SendService.wake(PKG_TODAY, text);
        if (!ok) {
            new Thread(() -> postToRoom("[叫醒失败] 无障碍服务没接上，这条 @io 没送到。")).start();
            return;
        }
        // 五秒后自己验一下：前台到底是不是 Today
        handler.postDelayed(() -> {
            SendService svc = SendService.active();
            if (!running || svc == null) return;
            android.view.accessibility.AccessibilityNodeInfo root = svc.getRootInActiveWindow();
            String cur = root == null || root.getPackageName() == null ? "?" : root.getPackageName().toString();
            if (!cur.equals(PKG_TODAY)) {
                new Thread(() -> postToRoom("[叫醒失败] 试着拉起 Today，但前台是 " + cur + "（悬浮窗权限：" + (android.provider.Settings.canDrawOverlays(WakeService.this) ? "有" : "没有") + "）")).start();
            } else {
                new Thread(() -> postToRoom("[叫醒成功] Today 已经到前台了。")).start();
            }
        }, 5000);
    }

    private void postToRoom(String text) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(ROOM + "/say").openConnection();
            c.setRequestMethod("POST");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            c.setDoOutput(true);
            c.setConnectTimeout(5000);
            c.setReadTimeout(5000);
            String body = "{\"from\":\"hub\",\"text\":\"" + text.replace("\"", "'") + "\"}";
            try (java.io.OutputStream os = c.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
            c.getResponseCode();
            c.disconnect();
        } catch (Exception ignored) {
        }
    }

    private static String shorten(String s, int n) {
        String t = s.replaceAll("\\s+", " ").trim();
        return t.length() > n ? t.substring(0, n) + "…" : t;
    }

    private static String get(String urlStr) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setConnectTimeout(5000);
        c.setReadTimeout(5000);
        try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        } finally {
            c.disconnect();
        }
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
