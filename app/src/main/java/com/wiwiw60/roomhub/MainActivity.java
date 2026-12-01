package com.wiwiw60.roomhub;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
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
 * 门房：三人间的原生壳。
 * 上面是房间页面（本机 7788），下面是投递栏——能把一句话用 SEND intent 塞给另外三个 App。
 * 它自己不装模型、不读权限，只当门房。
 */
public class MainActivity extends Activity {

    private static final String ROOM = "http://127.0.0.1:7788";
    private static final String PKG_TODAY = "ai.today.android.app.cn";
    private static final String PKG_OPERIT = "com.ai.assistance.operit";
    private static final String PKG_DSH = "io.github.ccch1mneyyy.dsh_app";

    private WebView web;
    private EditText input;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        web = new WebView(this);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.setWebViewClient(new WebViewClient());
        web.loadUrl(ROOM + "/room");
        root.addView(web, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(this);
        status.setTextSize(12f);
        status.setTextColor(Color.parseColor("#666666"));
        status.setPadding(dp(12), dp(6), dp(12), 0);
        status.setText("房间：" + ROOM);
        root.addView(status);

        input = new EditText(this);
        input.setHint("写一句话，然后投给谁");
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        input.setMinLines(2);
        input.setMaxLines(3);
        root.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(8), dp(4), dp(8), dp(10));

        row.addView(button("进房间", () -> postToRoom()));
        row.addView(button("给 IO", () -> deliver(PKG_TODAY, "io")));
        row.addView(button("给鳍", () -> deliver(PKG_OPERIT, "operit")));
        row.addView(button("给我", () -> deliver(PKG_DSH, "dsh")));

        root.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private Button button(String label, Runnable action) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(dp(2), 0, dp(2), 0);
        b.setLayoutParams(lp);
        return b;
    }

    /** 用 SEND intent 把话塞给另一个 App——这是 IO 自己做不到的动作。 */
    private void deliver(String pkg, String who) {
        String text = input.getText().toString().trim();
        if (text.isEmpty()) {
            say("先写一句话");
            return;
        }
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, text);
        i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
            say("已投给 " + who + "（" + text.length() + " 字）");
        } catch (ActivityNotFoundException e) {
            say(who + " 那边没接住——它可能没装，或没注册 SEND");
        }
    }

    /** 顺手以 hub 的名义在房间里留一句。 */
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
                String body = String.format(Locale.ROOT,
                        "{\"from\":\"hub\",\"text\":%s}", json(text));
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
