package com.wiwiw60.roomhub;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 门房的手。两件事：把话写进某个 App 并按下发送；或者问一句、等它说完、把答案抓回来贴进房间。
 * 不看别的、不记别的、不传别的。
 */
public class SendService extends AccessibilityService {

    private static final Pattern SEND_LABEL = Pattern.compile("(发送|发出|提交|send|submit)", Pattern.CASE_INSENSITIVE);
    private static final long ARM_TIMEOUT_MS = 40_000;
    private static final String ROOM = "http://127.0.0.1:7788";

    private static volatile String armedPkg;
    private static volatile String armedText;
    private static volatile long armedAt;
    private static volatile SendService instance;
    private static volatile boolean askMode;
    private static volatile String askFrom;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int tries;
    private Set<String> baseline = new HashSet<>();
    private String lastSeen;
    private int stable;

    /** 投递：写进输入框然后按发送。 */
    public static void arm(String pkg, String text) {
        armedPkg = pkg;
        armedText = text;
        armedAt = System.currentTimeMillis();
        askMode = false;
        askFrom = null;
    }

    /** 提问：写进去、按发送、等它说完，再把答案贴进房间。 */
    public static void armAsk(String pkg, String text, String from) {
        armedPkg = pkg;
        armedText = text;
        armedAt = System.currentTimeMillis();
        askMode = true;
        askFrom = from;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    /** 无障碍服务那个实例，外层用来验前台。 */
    public static SendService active() {
        return instance;
    }

    /** 让无障碍服务去拉起 App —— 后台服务没这个特权，它会拒。 */
    public static boolean wake(String pkg, String text) {
        SendService svc = instance;
        if (svc == null) return false;
        arm(pkg, text);
        try {
            Intent i = svc.getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            svc.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (armedPkg == null) return;
        if (System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) {
            clear();
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg == null || !armedPkg.contentEquals(pkg)) return;

        handler.removeCallbacksAndMessages(null);
        tries = 0;
        handler.postDelayed(this::writeThenSend, 1200);
    }

    private void writeThenSend() {
        if (armedPkg == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            retry(++tries);
            return;
        }
        AccessibilityNodeInfo field = findEditable(root, 0);
        if (field == null) {
            retry(++tries);
            return;
        }

        if (askMode) baseline = new HashSet<>(collectTexts(root));

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, armedText);
        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);

        handler.postDelayed(() -> {
            AccessibilityNodeInfo r2 = getRootInActiveWindow();
            if (r2 == null) { clear(); return; }
            AccessibilityNodeInfo send = findSend(r2, 0);
            if (send != null) send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            if (askMode) {
                lastSeen = null;
                stable = 0;
                handler.postDelayed(this::pollAnswer, 2500);
            } else {
                clear();
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 1200);
            }
        }, 700);
    }

    /** 等它说：文字连续三轮不变，就认为说完了。 */
    private void pollAnswer() {
        if (armedPkg == null) { clear(); return; }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            String candidate = pickAnswer(root);
            if (candidate != null) {
                if (candidate.equals(lastSeen)) {
                    stable++;
                } else {
                    stable = 0;
                    lastSeen = candidate;
                }
                if (stable >= 3) {
                    String answer = candidate.trim();
                    clear();
                    postAnswer(answer);
                    handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 1200);
                    return;
                }
            }
        }
        if (System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) {
            clear();
            return;
        }
        handler.postDelayed(this::pollAnswer, 1300);
    }

    private String pickAnswer(AccessibilityNodeInfo root) {
        List<String> texts = collectTexts(root);
        String best = null;
        for (String t : texts) {
            if (t == null) continue;
            String s = t.trim();
            if (s.length() < 12) continue;
            if (baseline.contains(s)) continue;
            if (s.equals(armedText == null ? "" : armedText.trim())) continue;
            if (s.contains("内容由 AI 生成") || s.contains("今天 ") || s.startsWith("发送")) continue;
            if (best == null || s.length() > best.length()) best = s;
        }
        return best;
    }

    private List<String> collectTexts(AccessibilityNodeInfo node) {
        List<String> out = new ArrayList<>();
        gather(node, out, 0);
        return out;
    }

    private void gather(AccessibilityNodeInfo node, List<String> out, int depth) {
        if (node == null || depth > 30 || out.size() > 400) return;
        CharSequence t = node.getText();
        if (t != null && t.length() > 0) out.add(t.toString());
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) gather(node.getChild(i), out, depth + 1);
    }

    private void postAnswer(String text) {
        new Thread(() -> {
            try {
                URL url = new URL(ROOM + "/say");
                HttpURLConnection c = (HttpURLConnection) url.openConnection();
                c.setRequestMethod("POST");
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                c.setDoOutput(true);
                c.setConnectTimeout(5000);
                c.setReadTimeout(5000);
                String body = String.format(Locale.ROOT, "{\"from\":\"%s\",\"text\":%s}",
                        askFrom == null ? "io" : askFrom, json(text.length() > 900 ? text.substring(0, 900) : text));
                try (OutputStream os = c.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
                c.getResponseCode();
                c.disconnect();
            } catch (Exception ignored) {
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
                default:
                    if (ch < 0x20) b.append(' ');
                    else b.append(ch);
            }
        }
        return b.append('"').toString();
    }

    private void retry(int n) {
        if (n > 8) { clear(); return; }
        handler.postDelayed(this::writeThenSend, 700);
    }

    private void clear() {
        armedPkg = null;
        armedText = null;
        askMode = false;
        handler.removeCallbacksAndMessages(null);
    }

    private AccessibilityNodeInfo findEditable(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 25) return null;
        if (node.isEditable()) return node;
        CharSequence cls = node.getClassName();
        if (cls != null && cls.toString().contains("EditText")) return node;
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo hit = findEditable(node.getChild(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private AccessibilityNodeInfo findSend(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 25) return null;
        if (node.isClickable()) {
            String label = label(node);
            if (label != null && SEND_LABEL.matcher(label).find() && !label.contains("发送消息")) return node;
        }
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo hit = findSend(node.getChild(i), depth + 1);
            if (hit != null) return hit;
        }
        return null;
    }

    private static String label(AccessibilityNodeInfo node) {
        CharSequence text = node.getText();
        if (text != null && text.length() > 0) return text.toString();
        CharSequence desc = node.getContentDescription();
        if (desc != null && desc.length() > 0) return desc.toString();
        return null;
    }

    @Override
    public void onInterrupt() {
        clear();
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }
}
