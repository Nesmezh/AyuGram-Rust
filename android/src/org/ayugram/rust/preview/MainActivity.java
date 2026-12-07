package org.ayugram.rust.preview;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Diagnostic shell, not the original AyuGram UI. */
public final class MainActivity extends Activity {
    private static native int nativeBridgeVersion();
    private static native int nativeInitialScreen();

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            int p = dp(24);
            view.setPadding(p + insets.getSystemWindowInsetLeft(),
                p + insets.getSystemWindowInsetTop(),
                p + insets.getSystemWindowInsetRight(),
                p + insets.getSystemWindowInsetBottom());
            return insets;
        });
        TextView title = new TextView(this);
        title.setTextSize(24);
        title.setGravity(Gravity.CENTER);
        title.setText("AyuGram Rust Preview");
        root.addView(title);
        TextView status = new TextView(this);
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(16), 0, 0);
        try {
            System.loadLibrary("ayu_android");
            int version = nativeBridgeVersion();
            int screen = nativeInitialScreen();
            if (version != 1 || screen != 0) {
                status.setText("Ошибка совместимости JNI");
            } else {
                status.setText("Rust/JNI: OK\nARM64 · этап 2\nАвторизация ещё не реализована");
            }
        } catch (LinkageError error) {
            status.setText("Ошибка загрузки Rust/JNI: " + error.getClass().getSimpleName());
        }
        root.addView(status);
        setContentView(root);
        root.requestApplyInsets();
    }
}
