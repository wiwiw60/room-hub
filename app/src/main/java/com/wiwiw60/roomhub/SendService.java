package com.wiwiw60.roomhub;

import android.accessibilityservice.AccessibilityService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.regex.Pattern;

/**
 * 只干一件事：门房说"我要把这句话送进某个 App"之后，
 * 在这个 App 的输入框里写进去，再替人点一下"发送"。
 * 别的什么都不看、不记、不传。
 */
public class SendService extends AccessibilityService {

    private static final Pattern SEND_LABEL = Pattern.compile("(发送|发出|提交|send|submit)", Pattern.CASE_INSENSITIVE);
    private static final long ARM_TIMEOUT_MS = 25_000;

    private static volatile String armedPkg;
    private static volatile String armedText;
    private static volatile long armedAt;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int step;

    public static void arm(String pkg, String text) {
        armedPkg = pkg;
        armedText = text;
        armedAt = System.currentTimeMillis();
    }

    public static boolean isArmed() {
        return armedPkg != null;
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
        step = 0;
        handler.postDelayed(this::writeThenSend, 1200);
    }

    /** 第一步：写字；第二步：点发送。 */
    private void writeThenSend() {
        if (armedPkg == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            retry(++step, 700);
            return;
        }

        AccessibilityNodeInfo field = findEditable(root, 0);
        if (field == null) {
            retry(++step, 700);
            return;
        }

        Bundle args = new Bundle();
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, armedText);
        field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args);

        handler.postDelayed(() -> {
            AccessibilityNodeInfo r2 = getRootInActiveWindow();
            if (r2 == null) return;
            AccessibilityNodeInfo send = findSend(r2, 0);
            if (send != null) {
                send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                clear();
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 1200);
            } else {
                clear();
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 1200);
            }
        }, 600);
    }

    private void retry(int n, long delay) {
        if (n > 8) {
            clear();
            return;
        }
        handler.postDelayed(this::writeThenSend, delay);
    }

    private void clear() {
        armedPkg = null;
        armedText = null;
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
            if (label != null && SEND_LABEL.matcher(label).find() && !label.contains("发送消息")) {
                return node;
            }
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
}
