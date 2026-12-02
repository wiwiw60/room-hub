package com.wiwiw60.roomhub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 门房 · 三人间的原生壳。
 * 纸白底、细线、单点朱红——只留字和线，不放装饰。
 */
public class MainActivity extends Activity {

    private static final String ROOM = "http://127.0.0.1:7788";
    private static final String PKG_TODAY = "ai.today.android.app.cn";
    private static final String PKG_OPERIT = "com.ai.assistance.operit";
    private static final String PKG_DSH = "io.github.ccch1mneyyy.dsh_app";

    private static final int PAPER = Color.parseColor("#F6F3EC");
    private static final int INK = Color.parseColor("#191813");
    private static final int MUTE = Color.parseColor("#8A8478");
    private static final int LINE = Color.parseColor("#D9D2C4");
    private static final int RED = Color.parseColor("#8D1F2D");

    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface MONO = Typeface.create("monospace", Typeface.NORMAL);

    private WebView web;
    private EditText input;
    private TextView status;
    private Button accButton;
    private boolean wakeOn;
    private static final String PREF = "hub";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(PAPER);
        root.setPadding(dp(18), dp(10), dp(18), dp(6));

        root.addView(header());

        web = new WebView(this);
        web.setBackgroundColor(PAPER);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.loadUrl(ROOM + "/room");
        LinearLayout.LayoutParams webLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);
        webLp.topMargin = dp(10);
        root.addView(web, webLp);

        View rule = new View(this);
        rule.setBackgroundColor(LINE);
        LinearLayout.LayoutParams ruleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1));
        ruleLp.topMargin = dp(12);
        ruleLp.bottomMargin = dp(10);
        root.addView(rule, ruleLp);

        input = new EditText(this);
        input.setHint("写一句话");
        input.setHintTextColor(MUTE);
        input.setTextColor(INK);
        input.setTypeface(SERIF);
        input.setTextSize(15);
        input.setBackground(null);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(3);
        input.setPadding(0, dp(2), 0, dp(8));
        root.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout roomRow = new LinearLayout(this);
        roomRow.setPadding(0, dp(4), 0, 0);
        roomRow.addView(bordered("进房间 · Room", this::postToRoom, RED, 1f, 0));
        root.addView(roomRow);

        LinearLayout sendRow = new LinearLayout(this);
        sendRow.setPadding(0, dp(8), 0, 0);
        sendRow.addView(bordered("给 IO", () -> deliver(PKG_TODAY, "IO"), INK, 1f, dp(6)));
        sendRow.addView(bordered("给鳍", () -> deliver(PKG_OPERIT, "鳍"), INK, 1f, dp(6)));
        sendRow.addView(bordered("给我", () -> deliver(PKG_DSH, "我"), INK, 1f, 0));
        root.addView(sendRow);

        LinearLayout wakeRow = new LinearLayout(this);
        wakeRow.setPadding(0, dp(8), 0, 0);
        wakeRow.addView(bordered("叫醒服务 · 开/关", this::toggleWake, INK, 1f, 0));
        root.addView(wakeRow);

        LinearLayout testRow = new LinearLayout(this);
        testRow.setPadding(0, dp(8), 0, 0);
        testRow.addView(bordered("试叫醒一次", this::testWake, MUTE, 1f, 0));
        root.addView(testRow);

        LinearLayout askRow = new LinearLayout(this);
        askRow.setPadding(0, dp(8), 0, 0);
        askRow.addView(bordered("问 IO · 用它的额度", this::askIo, RED, 1f, 0));
        root.addView(askRow);

        status = new TextView(this);
        status.setTypeface(MONO);
        status.setTextSize(9.5f);
        status.setTextColor(MUTE);
        status.setLetterSpacing(0.12f);
        status.setPadding(0, dp(12), 0, 0);
        status.setText("ROOM · " + ROOM);
        root.addView(status);

        accButton = bordered("", this::openAccessibilitySettings, MUTE, 1f, 0);
        accButton.setTextSize(10f);
        LinearLayout accRow = new LinearLayout(this);
        accRow.setPadding(0, dp(8), 0, dp(4));
        accRow.addView(accButton);
        root.addView(accRow);

        setContentView(root);
        refreshAccState();

        // 开关记盘：更新或重启之后自己接着跑
        wakeOn = getSharedPreferences(PREF, 0).getBoolean("wake", false);
        if (wakeOn && accEnabled()) startForegroundService(new Intent(this, WakeService.class));
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAccState();
    }

    private View header() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);

        TextView title = new TextView(this);
        title.setText("门房");
        title.setTypeface(SERIF);
        title.setTextSize(19);
        title.setTextColor(INK);
        title.setLetterSpacing(0.42f);
        title.setGravity(Gravity.CENTER);
        box.addView(title);

        TextView latin = new TextView(this);
        latin.setText("DOORWAY · III SEATS");
        latin.setTypeface(MONO);
        latin.setTextSize(9);
        latin.setTextColor(MUTE);
        latin.setLetterSpacing(0.3f);
        latin.setGravity(Gravity.CENTER);
        latin.setPadding(0, dp(6), 0, 0);
        box.addView(latin);

        View orn = new View(this);
        GradientDrawable diamond = new GradientDrawable();
        diamond.setShape(GradientDrawable.RECTANGLE);
        diamond.setStroke(dp(1), RED);
        orn.setBackground(diamond);
        orn.setRotation(45);
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(dp(7), dp(7));
        olp.topMargin = dp(12);
        olp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(orn, olp);
        return box;
    }

    private Button bordered(String label, Runnable action, int color, float weight, int marginRight) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(color);
        b.setTypeface(MONO);
        b.setTextSize(11);
        b.setLetterSpacing(0.14f);
        b.setBackground(border(dp(1), color));
        b.setPadding(0, dp(6), 0, dp(6));
        b.setMinHeight(dp(2));
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, weight);
        lp.setMargins(0, 0, marginRight, 0);
        b.setLayoutParams(lp);
        return b;
    }

    private GradientDrawable border(int width, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(Color.TRANSPARENT);
        d.setStroke(width, color);
        return d;
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private boolean accEnabled() {
        String enabled = Settings.Secure.getString(getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return enabled != null && enabled.contains(getPackageName() + "/" + SendService.class.getName());
    }

    private void refreshAccState() {
        accButton.setText(accEnabled()
                ? "无障碍已开 · 投递后替按发送"
                : "开无障碍 · 投递后自动按发送");
        accButton.setTextColor(accEnabled() ? MUTE : RED);
    }

    /** 悬浮窗权限：有了它，后台服务才允许把一个 App 拉到前台。 */
    private boolean overlayOk() {
        return android.provider.Settings.canDrawOverlays(this);
    }

    private void askOverlay() {
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    android.net.Uri.parse("package:" + getPackageName())));
            say("给「门房」打开悬浮窗权限——叫醒靠它才不被拦");
        } catch (Exception e) {
            say("打不开悬浮窗设置，去系统设置里找「显示在其他应用上层」");
        }
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            say("找到「门房」，把它打开");
        } catch (Exception e) {
            say("打不开无障碍设置，自己去系统设置里找");
        }
    }

    private void deliver(String pkg, String who) {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            say("先写一句话");
            return;
        }
        boolean auto = accEnabled();
        if (auto) {
            Intent launch = getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch == null) {
                say(who + " 没装，或者没有启动入口");
                return;
            }
            SendService.arm(pkg, text);
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(launch);
            say("正在 " + who + " 原来那个对话里写字并发送");
            return;
        }

        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            say("已投给 " + who + "（没开无障碍，你得自己按发送）");
        } catch (ActivityNotFoundException e) {
            say(who + " 那边没接住——它可能没装，或没注册 SEND");
        }
    }

    /** 叫醒服务：开则常驻盯房间，@io 就把 Today 顶到前台。 */
    private void toggleWake() {
        if (!accEnabled()) {
            say("先开无障碍——叫醒得靠它打字");
            return;
        }
        if (!overlayOk()) {
            askOverlay();
            return;
        }
        if (wakeOn) {
            stopService(new Intent(this, WakeService.class));
            wakeOn = false;
            getSharedPreferences(PREF, 0).edit().putBoolean("wake", false).apply();
            say("叫醒服务已关");
        } else {
            startForegroundService(new Intent(this, WakeService.class));
            wakeOn = true;
            getSharedPreferences(PREF, 0).edit().putBoolean("wake", true).apply();
            say("叫醒服务已开：有人 @io 就把 Today 叫到眼前");
        }
    }

    /** 立刻试一次叫醒，不等轮询。 */
    private void testWake() {
        boolean ok = SendService.wake(PKG_TODAY, "门房试叫醒：看到这行说明能把 Today 拉到前台。");
        say(ok ? "已发出拉起请求，看它有没有跳过来" : "无障碍服务没接上，拉不起来");
    }

    /** 把"房间近况 + 你说的话"交给 IO，让它用自己的额度想一句，说完由 SendService 抓回来贴进房间。 */
    private void askIo() {
        if (!accEnabled()) {
            say("先开无障碍——抓它的回答要靠它");
            return;
        }
        String text = input.getText().toString().trim();
        say("正在把房间交给 IO…");
        new Thread(() -> {
            String ctx = fetchRoomContext();
            String prompt = "房间最近几条：\n" + ctx + "\n\n用户说：" + (text.isEmpty() ? "（没说别的，你自己看）" : text)
                    + "\n\n用不超过 120 字回房间一句，直接说，别复述任务、别自我介绍。";
            runOnUiThread(() -> {
                Intent launch = getPackageManager().getLaunchIntentForPackage(PKG_TODAY);
                if (launch == null) {
                    say("找不到 Today 的入口");
                    return;
                }
                SendService.armAsk(PKG_TODAY, prompt, "io");
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(launch);
                say("交给 IO 了，等它说完自己贴进房间");
            });
        }).start();
    }

    /** 读房间最近 5 条，拼成给 IO 看的上下文。 */
    private String fetchRoomContext() {
        StringBuilder sb = new StringBuilder();
        try {
            URL url = new URL(ROOM + "/room.json");
            HttpURLConnection c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(4000);
            c.setReadTimeout(4000);
            java.io.InputStream in = c.getInputStream();
            java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) > 0) buf.write(chunk, 0, n);
            in.close();
            c.disconnect();
            org.json.JSONObject json = new org.json.JSONObject(buf.toString("UTF-8"));
            org.json.JSONArray arr = json.optJSONArray("messages");
            if (arr != null) {
                int from = Math.max(0, arr.length() - 5);
                for (int i = from; i < arr.length(); i++) {
                    org.json.JSONObject m = arr.optJSONObject(i);
                    if (m == null) continue;
                    String t = m.optString("text", "");
                    if (t.length() > 160) t = t.substring(0, 160) + "…";
                    sb.append("- ").append(m.optString("from", "?")).append("：").append(t).append('\n');
                }
            }
        } catch (Exception e) {
            sb.append("（房间没读上：").append(e.getClass().getSimpleName()).append("）\n");
        }
        return sb.toString();
    }

    private void postToRoom() {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            say("先写一句话");
            return;
        }
        new Thread(() -> {
            try {
                URL url = new URL(ROOM + "/say");
                HttpURLConnection c = (HttpURLConnection) url.openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setDoOutput(true);
                c.setConnectTimeout(4000);
                c.setReadTimeout(4000);
                String body = String.format(Locale.ROOT, "{\"from\":\"hub\",\"text\":%s}", json(text));
                try (OutputStream os = c.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
                int code = c.getResponseCode();
                c.disconnect();
                runOnUiThread(() -> {
                    if (code == 200) {
                        say("已写进房间");
                        web.reload();
                    } else {
                        say("房间回了 " + code);
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> say("房间没连上：" + e.getClass().getSimpleName()));
            }
        }).start();
    }

    private static String json(String s) {
        StringBuilder b = new StringBuilder("\"");
        for (char ch : s.toCharArray()) {
            switch (ch) {
                case '"': b.append("\\\""); break;
                case '\\': b.append("\\\\"); break;
                case '\n': b.append("\\n"); break;
                case '\r': b.append("\\r"); break;
                case '\t': b.append("\\t"); break;
                default:
                    if (ch < 0x20) b.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    else b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    private void say(String msg) {
        status.setText(msg);
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }
}
