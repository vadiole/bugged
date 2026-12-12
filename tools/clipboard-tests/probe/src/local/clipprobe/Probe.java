package local.clipprobe;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.PersistableBundle;
import android.util.Base64;
import android.util.Log;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public class Probe extends Activity {
    static final String TAG = "ClipProbe";
    private ClipboardManager clipboard;
    private Handler handler;
    private EditText edit;
    private Button button;
    private Intent args;
    private String current;
    private boolean started;
    private boolean sharing;
    private boolean reported;
    private int attempts;
    private final ClipboardManager.OnPrimaryClipChangedListener listener = this::onClipChanged;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        clipboard = getSystemService(ClipboardManager.class);
        handler = new Handler(getMainLooper());
        args = getIntent();
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 160, 48, 48);
        button = new Button(this);
        button.setText(text("label", "Copy link"));
        button.setOnClickListener(v -> put(current));
        edit = new EditText(this);
        edit.setText(text("field", "hello"));
        layout.addView(button);
        layout.addView(edit);
        layout.setFocusableInTouchMode(true);
        setContentView(layout);
        layout.requestFocus();
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        clipboard.addPrimaryClipChangedListener(listener);
    }

    @Override protected void onDestroy() {
        clipboard.removePrimaryClipChangedListener(listener);
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused) return;
        if (!started) {
            started = true;
            handler.postDelayed(this::start, number("delay", 400));
        } else if (sharing) {
            sharing = false;
            handler.postDelayed(this::report, number("wait", 2500));
        }
    }

    private void start() {
        String how = text("how", "silent");
        String keyboard = text("keyboard", "none");
        if ("before".equals(keyboard)) {
            showKeyboard();
            handler.postDelayed(() -> copy(how), number("settle", 1500));
        } else {
            copy(how);
        }
    }

    private void copy(String how) {
        current = decode(args.getStringExtra("data"));
        if ("share".equals(how)) {
            sharing = true;
            Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, current);
            startActivity(Intent.createChooser(send, null));
            return;
        }
        if (!"none".equals(how)) act(how);
        String toast = args.getStringExtra("toast");
        if (toast != null) Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
        int repeat = number("repeat", 0);
        if (repeat > 0) handler.postDelayed(() -> {
            current = decode(args.getStringExtra("data2"));
            act(how);
        }, repeat);
        int after = "after".equals(text("keyboard", "none")) ? number("open", 1000) : -1;
        if (after >= 0) handler.postDelayed(this::showKeyboard, after);
        handler.postDelayed(this::report, Math.max(repeat, after) + number("wait", 2500));
    }

    private void act(String how) {
        if ("click".equals(how)) button.performClick();
        else put(current);
    }

    private void showKeyboard() {
        edit.requestFocus();
        edit.setSelection(edit.length());
        getSystemService(InputMethodManager.class).showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
    }

    private void put(String text) {
        ClipData clip = ClipData.newPlainText("probe", text);
        if (args.getBooleanExtra("suppress", false)) {
            PersistableBundle extras = new PersistableBundle();
            extras.putBoolean("com.android.systemui.SUPPRESS_CLIPBOARD_OVERLAY", true);
            clip.getDescription().setExtras(extras);
        }
        clipboard.setPrimaryClip(clip);
        Log.i(TAG, "WROTE len=" + text.length());
    }

    private void onClipChanged() {
        ClipDescription description = clipboard.getPrimaryClipDescription();
        if (description == null) return;
        Log.i(TAG, "CHANGED at=" + description.getTimestamp() + " label=" + description.getLabel());
    }

    private void report() {
        if (reported) return;
        if (!hasWindowFocus()) {
            handler.postDelayed(this::report, 200);
            return;
        }
        ClipData clip = clipboard.getPrimaryClip();
        if (clip == null && attempts++ < 15) {
            handler.postDelayed(this::report, 200);
            return;
        }
        reported = true;
        CharSequence value = clip == null || clip.getItemCount() == 0 ? null : clip.getItemAt(0).getText();
        String token = text("token", "manual");
        try (FileOutputStream out = openFileOutput(token, MODE_PRIVATE)) {
            out.write((value == null ? "" : value.toString()).getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            Log.e(TAG, "write failed", e);
        }
        WindowInsets insets = getWindow().getDecorView().getRootWindowInsets();
        boolean ime = insets != null && insets.isVisible(WindowInsets.Type.ime());
        Log.i(TAG, "DONE token=" + token + " ime=" + ime + " len=" + (value == null ? -1 : value.length()));
    }

    private String text(String key, String fallback) {
        String value = args.getStringExtra(key);
        return value == null ? fallback : value;
    }

    private int number(String key, int fallback) {
        return args.getIntExtra(key, fallback);
    }

    private static String decode(String data) {
        return data == null ? "" : new String(Base64.decode(data, 0), StandardCharsets.UTF_8);
    }
}
