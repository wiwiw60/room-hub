package com.wiwiw60.roomhub;

import android.accessibilityservice.AccessibilityService;
import android.os.Handler;
import android.os.Looper;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.regex.Pattern;

/**
 * 只干一件事：投递之后，在目标 App 里找到那个"发送"键，替人点一下。
 * 别的什么都不看、不记、不传。
 */
public class SendService extends AccessibilityService {

    private static final Pattern SEND_LABEL = Pattern.compile("(发送|发出|提交|send|submit)", Pattern.CASE_INSENSITIVE);
    private static final long ARM_TIMEOUT_MS = 15_000;
    private static final int MAX_TRIES = 6;

    private static volatile String armedPkg;
    private static volatile long armedAt;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private int tries;

    /** 门房在发 SEND 之前叫一声，告诉它"等一下去点谁的发送键"。 */
    public static void arm(String pkg) {
        armedPkg = pkg;
        armedAt = System.currentTimeMillis();
    }

    public static boolean isArmed() {
        return armedPkg != null;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (armedPkg == null) return;
        if (System.currentTimeMillis() - armedAt > ARM_TIMEOUT_MS) {
            armedPkg = null;
            return;
        }
        CharSequence pkg = event.getPackageName();
        if (pkg == null || !armedPkg.contentEquals(pkg)) return;

        tries = 0;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(this::attempt, 1000);
    }

    private void attempt() {
        if (armedPkg == null) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            AccessibilityNodeInfo send = find(root, 0);
            if (send != null) {
                send.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                armedPkg = null;
                handler.postDelayed(() -> performGlobalAction(GLOBAL_ACTION_BACK), 900);
                return;
            }
        }
        if (++tries < MAX_TRIES) {
            handler.postDelayed(this::attempt, 700);
        } else {
            armedPkg = null;
        }
    }

    private AccessibilityNodeInfo find(AccessibilityNodeInfo node, int depth) {
        if (node == null || depth > 25) return null;
        if (node.isClickable()) {
            String label = label(node);
            if (label != null && SEND_LABEL.matcher(label).find() && !label.contains("发送消息")) return node;
        }
        Deque<AccessibilityNodeInfo> queue = new ArrayDeque<>();
        int n = node.getChildCount();
        for (int i = 0; i < n; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo hit = find(child, depth + 1);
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
        armedPkg = null;
    }
}
