package local.clipprobe;

import android.accessibilityservice.AccessibilityService;
import android.content.BroadcastReceiver;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.util.Log;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import java.util.ArrayList;
import java.util.List;

public class Driver extends AccessibilityService {
    static final String TAG = "ClipDriver";
    static final String OVERLAY = "com.android.systemui:id/clipboard_ui";
    static final String DISMISS = "com.android.systemui:id/dismiss_button";
    static Driver instance;

    @Override protected void onServiceConnected() {
        instance = this;
        Log.i(TAG, "CONNECTED");
    }

    @Override public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {}

    @Override public void onInterrupt() {}

    String handle(Intent intent) {
        String action = intent.getStringExtra("action");
        if ("click".equals(action)) return click(intent.getStringExtra("id"));
        if ("overlay".equals(action)) return "overlay=" + !find(OVERLAY).isEmpty();
        if ("dismiss".equals(action)) {
            List<AccessibilityNodeInfo> buttons = find(DISMISS);
            boolean clicked = false;
            for (AccessibilityNodeInfo node : buttons) clicked |= node.performAction(AccessibilityNodeInfo.ACTION_CLICK);
            return "dismissed=" + clicked + " overlay=" + !find(OVERLAY).isEmpty();
        }
        return "unknown";
    }

    private String click(String suffixes) {
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root == null) continue;
            for (String suffix : suffixes.split(",")) {
                AccessibilityNodeInfo node = search(root, suffix);
                if (node != null) return "clicked=" + node.performAction(AccessibilityNodeInfo.ACTION_CLICK) + " id=" + node.getViewIdResourceName();
            }
        }
        return "clicked=false";
    }

    private AccessibilityNodeInfo search(AccessibilityNodeInfo node, String suffix) {
        String id = node.getViewIdResourceName();
        if (id != null && id.endsWith(suffix) && node.isClickable() && node.isVisibleToUser()) return node;
        for (int i = 0; i < node.getChildCount(); i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child == null) continue;
            AccessibilityNodeInfo found = search(child, suffix);
            if (found != null) return found;
        }
        return null;
    }

    private List<AccessibilityNodeInfo> find(String id) {
        List<AccessibilityNodeInfo> found = new ArrayList<>();
        for (AccessibilityWindowInfo window : getWindows()) {
            AccessibilityNodeInfo root = window.getRoot();
            if (root != null) found.addAll(root.findAccessibilityNodeInfosByViewId(id));
        }
        return found;
    }

    public static class Command extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            Driver driver = instance;
            String result;
            if ("clear".equals(intent.getStringExtra("action"))) {
                context.getSystemService(ClipboardManager.class).clearPrimaryClip();
                result = "cleared=" + !context.getSystemService(ClipboardManager.class).hasPrimaryClip();
            } else {
                result = driver == null ? "driver=off" : driver.handle(intent);
            }
            Log.i(TAG, "RESULT " + intent.getStringExtra("action") + " " + result);
            setResultData(result);
        }
    }
}
