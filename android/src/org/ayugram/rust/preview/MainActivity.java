package org.ayugram.rust.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.ScrollView;
import android.widget.TextView;

/** Android rendering adapter. Geometry, theme slots and swipe decisions are in Rust.
 * No network, credentials, or simulated authorization. */
public final class MainActivity extends Activity {
    private static native int nativeBridgeVersion();
    private static native int nativeMetric(int w, int h, int density, int index);
    private static native int nativePage(int page, int dx, int dy, int density);
    private static native int nativeColor(boolean dark, int slot);

    // Upstream strings.xml and IntroActivity page order. Exact APK strings still need comparison.
    private static final String[] TITLES = {"Telegram", "Fast", "Free", "Powerful", "Secure", "Cloud-Based"};
    private static final String[] MESSAGES = {
        "The world's **fastest** messaging app.\nIt is **free** and **secure**.",
        "**Telegram** delivers messages faster than\nany other application.",
        "**Telegram** provides free unlimited cloud storage for chats and media.",
        "**Telegram** has no limits on\nthe size of your media and chats.",
        "**Telegram** keeps your messages safe\nfrom hacker attacks.",
        "**Telegram** lets you access your messages\nfrom multiple devices."
    };

    private boolean dark;
    private int page;
    private IntroView intro;
    private ScrollView scroll;

    private int density() { return Math.round(getResources().getDisplayMetrics().density * 1000); }
    private int dp(float v) { return (int) Math.ceil(v * getResources().getDisplayMetrics().density); }
    private int color(int slot) { return nativeColor(dark, slot); }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        try {
            System.loadLibrary("ayu_android");
            if (nativeBridgeVersion() != 1) throw new LinkageError("JNI version mismatch");
        } catch (LinkageError error) {
            TextView failure = new TextView(this);
            failure.setText("Ошибка Rust/JNI: " + error.getClass().getSimpleName());
            setContentView(failure);
            return;
        }
        dark = state != null ? state.getBoolean("dark")
            : (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        page = state == null ? 0 : Math.max(0, Math.min(5, state.getInt("page")));
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        intro = new IntroView(this);
        scroll.addView(intro, new ScrollView.LayoutParams(-1, -2));
        scroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
                return insets;
            }
        });
        setContentView(scroll);
        scroll.requestApplyInsets();
        applyTheme();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("dark", dark);
        out.putInt("page", page);
        super.onSaveInstanceState(out);
    }

    private void applyTheme() {
        scroll.setBackgroundColor(color(0));
        getWindow().setStatusBarColor(color(0));
        getWindow().setNavigationBarColor(color(0));
        int flags = dark ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        if (!dark && android.os.Build.VERSION.SDK_INT >= 26) flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        getWindow().getDecorView().setSystemUiVisibility(flags);
        intro.refresh();
    }

    private Typeface font(String file, String fallback) {
        try { return Typeface.createFromAsset(getAssets(), "fonts/" + file); }
        catch (RuntimeException missing) { return Typeface.create(fallback, Typeface.NORMAL); }
    }

    private static CharSequence styled(String source) {
        StringBuilder plain = new StringBuilder();
        java.util.ArrayList<int[]> spans = new java.util.ArrayList<>();
        int start = -1;
        for (int i = 0; i < source.length();) {
            if (source.startsWith("**", i)) {
                if (start < 0) start = plain.length();
                else { spans.add(new int[]{start, plain.length()}); start = -1; }
                i += 2;
            } else plain.append(source.charAt(i++));
        }
        SpannableString result = new SpannableString(plain.toString());
        for (int[] span : spans) result.setSpan(new StyleSpan(Typeface.BOLD), span[0], span[1], Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return result;
    }

    private final class IntroView extends ViewGroup {
        private final TextView title, message, start, theme, note;
        private final View dots;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int[] metrics = new int[7];
        private int cachedWidth = -1, cachedHeight = -1, cachedDensity = -1;
        private float downX, downY;

        IntroView(Context c) {
            super(c);
            title = text(c, 26, font("rmedium.ttf", "sans-serif-medium"));
            message = text(c, 15, font("rregular.ttf", "sans-serif"));
            start = text(c, 15, font("rmedium.ttf", "sans-serif-medium"));
            start.setText("Start Messaging");
            start.setClickable(true);
            start.setFocusable(true);
            start.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    new AlertDialog.Builder(MainActivity.this)
                        .setMessage("Preview: Telegram authorization is not implemented.")
                        .setPositiveButton(android.R.string.ok, null).show();
                }
            });
            theme = text(c, 15, Typeface.DEFAULT);
            theme.setClickable(true);
            theme.setFocusable(true);
            theme.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    dark = !dark;
                    applyTheme();
                }
            });
            note = text(c, 12, Typeface.DEFAULT);
            note.setText("Preview • original animation not yet ported");
            dots = new View(c) {
                @Override protected void onDraw(Canvas canvas) {
                    for (int i = 0; i < 6; i++) {
                        paint.setColor(color(i == page ? 6 : 5));
                        float left = dp(11) * i;
                        canvas.drawRoundRect(left, 0, left + dp(5), dp(5), dp(2.5f), dp(2.5f), paint);
                    }
                }
            };
            addView(title); addView(message); addView(start); addView(theme); addView(note); addView(dots);
            refresh();
        }

        private TextView text(Context c, int size, Typeface typeface) {
            TextView t = new TextView(c);
            t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, size);
            t.setGravity(Gravity.CENTER);
            t.setTypeface(typeface);
            return t;
        }

        private GradientDrawable button(int value) {
            GradientDrawable drawable = new GradientDrawable();
            drawable.setColor(value);
            drawable.setCornerRadius(dp(6));
            return drawable;
        }

        void refresh() {
            title.setText(TITLES[page]);
            message.setText(styled(MESSAGES[page]));
            title.setTextColor(color(1));
            message.setTextColor(color(2));
            note.setTextColor(color(2));
            start.setTextColor(color(4));
            StateListDrawable background = new StateListDrawable();
            background.addState(new int[]{android.R.attr.state_pressed}, button(color(7)));
            background.addState(new int[0], button(color(3)));
            start.setBackground(background);
            theme.setText(dark ? "Day" : "Night");
            theme.setTextColor(color(3));
            theme.setContentDescription(dark ? "Switch to day theme" : "Switch to night theme");
            dots.setContentDescription("Page " + (page + 1) + " of 6");
            dots.invalidate();
            requestLayout();
        }

        @Override protected void onMeasure(int ws, int hs) {
            int w = Math.max(1, MeasureSpec.getSize(ws));
            int viewport = scroll == null ? 0 : scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
            int h = Math.max(MeasureSpec.getSize(hs), viewport);
            if (h <= 0) h = getResources().getDisplayMetrics().heightPixels;
            int d = density();
            if (w != cachedWidth || h != cachedHeight || d != cachedDensity) {
                for (int i = 0; i < metrics.length; i++) metrics[i] = nativeMetric(w, h, d, i);
                cachedWidth = w; cachedHeight = h; cachedDensity = d;
            }
            setMeasuredDimension(w, metrics[0]);
            wrap(title, w - dp(36)); wrap(message, w - dp(32)); wrap(note, w - dp(32));
            exact(start, metrics[1], dp(50));
            exact(theme, dp(64), dp(64));
            exact(dots, dp(66), dp(5));
        }

        private void wrap(View v, int width) {
            v.measure(MeasureSpec.makeMeasureSpec(Math.max(1, width), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        }

        private void exact(View v, int w, int h) {
            v.measure(MeasureSpec.makeMeasureSpec(Math.max(1, w), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(Math.max(1, h), MeasureSpec.EXACTLY));
        }

        private void place(View v, int x, int y) {
            v.layout(x, y, x + v.getMeasuredWidth(), y + v.getMeasuredHeight());
        }

        private void center(View v, int y) { place(v, (getMeasuredWidth() - v.getMeasuredWidth()) / 2, y); }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            center(note, metrics[6] + (dp(150) - note.getMeasuredHeight()) / 2);
            center(title, metrics[3]);
            center(message, Math.max(metrics[4], metrics[3] + title.getMeasuredHeight()));
            center(dots, Math.max(metrics[5], message.getBottom() + dp(4)));
            center(start, Math.max(metrics[2], dots.getBottom() + dp(8)));
            place(theme, Math.max(0, getMeasuredWidth() - dp(68)), dp(4));
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                downX = event.getX(); downY = event.getY();
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                float dx = Math.abs(event.getX() - downX), dy = Math.abs(event.getY() - downY);
                if (dx > dp(12) && dx > dy) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
            }
            return false;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX(); downY = event.getY(); return true;
                case MotionEvent.ACTION_MOVE:
                    if (Math.abs(event.getX() - downX) > Math.abs(event.getY() - downY))
                        getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                case MotionEvent.ACTION_UP:
                    int next = nativePage(page, Math.round(event.getX() - downX),
                        Math.round(event.getY() - downY), density());
                    if (next != page) { page = next; refresh(); }
                    getParent().requestDisallowInterceptTouchEvent(false);
                    performClick();
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default: return true;
            }
        }
        @Override public boolean performClick() { super.performClick(); return true; }
    }
}
