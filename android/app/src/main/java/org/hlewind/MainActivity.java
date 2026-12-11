package org.hlewind;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Runs one Windows program on the HLEWind core and shows its screen. */
public class MainActivity extends Activity {

    private static final String ASSET = "reversi.exe";
    private static final int STEP_BUDGET = 2_000_000;

    private final Object lock = new Object();
    private long core;
    private volatile boolean running;
    private Thread thread;
    private ScreenView view;
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xFF15181C);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10, getResources().getDisplayMetrics()));
        bar.setPadding(pad, pad / 2, pad, pad / 2);
        bar.setBackgroundColor(0xFF101216);

        TextView title = new TextView(this);
        title.setText("HLEWind");
        title.setTextColor(0xFFE8E8E8);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(15);
        bar.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        status = new TextView(this);
        status.setTextColor(0xFF8FB4D9);
        status.setTextSize(12);
        status.setPadding(pad, 0, 0, 0);
        status.setText("loading " + ASSET + "...");
        bar.addView(status, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        root.addView(bar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        view = new ScreenView(this);
        view.setTouchListener((x, y, buttons) -> {
            synchronized (lock) {
                if (core != 0 && running) Native.mouse(core, x, y, buttons);
            }
        });
        root.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(root);
        startEmulator();
    }

    private byte[] readAsset(String name) throws IOException {
        InputStream in = getAssets().open(name);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(1024, in.available()));
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private void startEmulator() {
        byte[] exe;
        try {
            exe = readAsset(ASSET);
        } catch (IOException e) {
            status.setText("cannot read asset: " + e.getMessage());
            return;
        }
        synchronized (lock) {
            core = Native.open(exe);
        }
        if (core == 0) {
            status.setText("not a 16-bit Windows program: " + ASSET);
            return;
        }
        status.setText(ASSET);
        running = true;
        thread = new Thread(this::loop, "hlewind-core");
        thread.start();
    }

    private void loop() {
        int[] pixels = new int[640 * 480];
        while (running) {
            int state;
            boolean dirty;
            int w, h;
            synchronized (lock) {
                if (core == 0) break;
                state = Native.run(core, STEP_BUDGET);
                dirty = Native.dirty(core) != 0;
                w = Native.width(core);
                h = Native.height(core);
                if (dirty) {
                    if (pixels.length < w * h) pixels = new int[w * h];
                    Native.screen(core, pixels);
                }
            }
            if (dirty) {
                final int[] src = pixels.clone();
                final int fw = w, fh = h;
                runOnUiThread(() -> view.setFrame(src, fw, fh));
            }
            if (state == 2) {
                runOnUiThread(() -> status.setText("program ended"));
                break;
            }
            // Idle means the program waits for input: do not spin.
            if (state == 0 && !dirty) {
                SystemClock.sleep(8);
            }
        }
    }

    @Override
    protected void onDestroy() {
        running = false;
        if (thread != null) {
            try {
                thread.join(500);
            } catch (InterruptedException ignored) {
            }
        }
        synchronized (lock) {
            if (core != 0) {
                Native.close(core);
                core = 0;
            }
        }
        super.onDestroy();
    }
}
