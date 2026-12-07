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
 * Authorization requests are delegated to the Rust MTProto client. */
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
        if (state != null && state.getBoolean("authVisible")) openAuth();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("dark", dark);
        out.putInt("page", page);
        out.putBoolean("authVisible", authVisible);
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


    // Explicitly identified third-party client. No credentials in preferences, logs or bundles.
    private static native String nativeAuth(int action, String value);
    private static final java.util.concurrent.ExecutorService AUTH_WORKER =
        java.util.concurrent.Executors.newSingleThreadExecutor();
    private android.widget.LinearLayout authRoot;
    private android.widget.EditText authInput;
    private TextView authStatus, authButton;
    private boolean authVisible, busy;
    private String authStage = "phone";
    private boolean ru() { return "ru".equals(java.util.Locale.getDefault().getLanguage()); }
    private String tr(String en, String russian) { return ru() ? russian : en; }
    private TextView authText(String value, int size, int tint) {
        TextView t = new TextView(this);
        t.setText(value); t.setTextSize(size); t.setTextColor(tint);
        t.setTypeface(font("rregular.ttf", "sans-serif"));
        return t;
    }
    private void addAuth(View view, int height, int margin) {
        android.widget.LinearLayout.LayoutParams lp = new android.widget.LinearLayout.LayoutParams(-1, height < 0 ? height : dp(height));
        lp.topMargin = dp(margin);
        authRoot.addView(view, lp);
    }
    private TextView authAction(String label, final Runnable task) {
        TextView t = authText(label, 16, color(3));
        t.setGravity(Gravity.CENTER); t.setClickable(true); t.setFocusable(true);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (!busy) task.run(); }
        });
        return t;
    }
    private void showAuth(String stage) {
        authVisible = true; authStage = stage;
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView authScroll = new ScrollView(this);
        authScroll.setFillViewport(true); authScroll.setBackgroundColor(color(0));
        authRoot = new android.widget.LinearLayout(this);
        authRoot.setOrientation(android.widget.LinearLayout.VERTICAL);
        authRoot.setPadding(dp(24), dp(12), dp(24), dp(24));
        authScroll.addView(authRoot, new ScrollView.LayoutParams(-1, -2));
        authScroll.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override public WindowInsets onApplyWindowInsets(View v, WindowInsets i) {
                v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(),
                    i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom()); return i;
            }
        });
        setContentView(authScroll); authScroll.requestApplyInsets();
        TextView brand = authText("AyuGram Rust Preview", 14, color(2));
        addAuth(brand, 32, 0);
        authInput = null; authButton = null;
        if ("ready".equals(stage)) {
            addAuth(authText(tr("Chats", "Чаты"), 24, color(1)), 52, 4);
            addAuth(authAction(tr("Refresh", "Обновить"), new Runnable() {
                @Override public void run() { requestAuth(4, ""); }
            }), 48, 0);
            addAuth(authAction(tr("Log out", "Выйти"), new Runnable() {
                @Override public void run() {
                    new AlertDialog.Builder(MainActivity.this).setMessage(tr("Log out of this session?", "Выйти из этой сессии?"))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(android.R.string.ok, new android.content.DialogInterface.OnClickListener() {
                            @Override public void onClick(android.content.DialogInterface d, int which) { requestAuth(5, ""); }
                        }).show();
                }
            }), 48, 0);
            authStatus = authText("", 14, color(2)); addAuth(authStatus, -2, 8);
            return;
        }
        final int action = "code".equals(stage) ? 2 : "password".equals(stage) ? 3 : 1;
        String title = action == 1 ? tr("Your phone number", "Ваш номер телефона")
            : action == 2 ? tr("Enter code", "Введите код") : tr("Two-Step Verification", "Двухэтапная аутентификация");
        TextView head = authText(title, 24, color(1)); head.setGravity(Gravity.CENTER);
        addAuth(head, -2, 28);
        TextView desc = authText(action == 1 ? tr("Enter your phone number in international format.", "Введите номер в международном формате.")
            : action == 2 ? tr("Enter the code sent by Telegram.", "Введите код, отправленный Telegram.")
            : tr("Enter your cloud password.", "Введите облачный пароль."), 16, color(2));
        desc.setGravity(Gravity.CENTER); addAuth(desc, -2, 16);
        authInput = new android.widget.EditText(this);
        authInput.setSingleLine(true); authInput.setTextColor(color(1));
        authInput.setHintTextColor(color(2)); authInput.setTextSize(20);
        authInput.setSaveEnabled(false);
        if (android.os.Build.VERSION.SDK_INT >= 26) authInput.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        authInput.setInputType(action == 1 ? android.text.InputType.TYPE_CLASS_PHONE :
            action == 2 ? android.text.InputType.TYPE_CLASS_NUMBER :
            android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);
        authInput.setHint(action == 1 ? "+49…" : action == 2 ? tr("Code", "Код") : tr("Password", "Пароль"));
        addAuth(authInput, 56, 24);
        authButton = authAction(tr("Next", "Далее"), new Runnable() {
            @Override public void run() {
                String value = authInput.getText().toString();
                if (action == 1) value = value.replace(" ", "").replace("-", "").replace("(", "").replace(")", "");
                if (action != 3) value = value.trim();
                authInput.setText("");
                requestAuth(action, value);
            }
        });
        GradientDrawable bg = new GradientDrawable(); bg.setColor(color(3)); bg.setCornerRadius(dp(6));
        authButton.setBackground(bg); authButton.setTextColor(color(4)); addAuth(authButton, 50, 20);
        if (action != 1) addAuth(authAction(tr("Change phone number", "Изменить номер телефона"), new Runnable() {
            @Override public void run() { requestAuth(6, ""); }
        }), 48, 8);
        authStatus = authText("", 14, color(2)); addAuth(authStatus, -2, 12);
    }
    private void requestAuth(final int action, final String value) {
        if (busy) return;
        busy = true;
        if (authInput != null) authInput.setEnabled(false);
        if (authButton != null) authButton.setEnabled(false);
        if (authStatus != null) authStatus.setText(tr("Connecting…", "Подключение…"));
        AUTH_WORKER.execute(new Runnable() {
            @Override public void run() {
                final String result = nativeAuth(action, value);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (isFinishing() || isDestroyed()) return;
                        if (authInput != null) authInput.setEnabled(true);
                        if (authButton != null) authButton.setEnabled(true);
                        handleAuth(result == null ? "state_error" : result);
                    }
                });
            }
        });
    }
    private void handleAuth(String result) {
        if ("ready".equals(result)) { showAuth("ready"); requestAuth(4, ""); return; }
        if ("phone".equals(result) || "code".equals(result) || "password".equals(result)) { showAuth(result); return; }
        if (result.startsWith("dialogs:")) {
            showAuth("ready");
            try {
                org.json.JSONArray rows = new org.json.JSONArray(result.substring(8));
                for (int i = 0; i < rows.length(); i++) {
                    TextView row = authText(rows.getString(i), 17, color(1));
                    row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(8), 0, dp(8), 0);
                    addAuth(row, 64, 0);
                    View line = new View(this); line.setBackgroundColor(color(5)); addAuth(line, 1, 0);
                }
                if (rows.length() == 0) authStatus.setText(tr("No chats", "Нет чатов"));
            } catch (org.json.JSONException e) { authStatus.setText(tr("Unable to load chats", "Не удалось загрузить чаты")); }
            return;
        }
        if ("unconfigured".equals(result)) {
            showAuth("phone");
            authInput.setEnabled(false); authButton.setEnabled(false);
            authStatus.setText(tr("Developer API credentials are not configured in this build. Do not enter account data.",
                "В этой сборке не настроены API ID и API Hash разработчика. Не вводите данные аккаунта."));
            return;
        }
        if ("signup".equals(result) || "restart".equals(result)) showAuth("phone");
        String message;
        switch (result) {
            case "phone_error": message = tr("Check your phone number or try again later.", "Проверьте номер или повторите позже."); break;
            case "code_error": message = tr("Invalid or expired code. Try again or change number.", "Неверный или просроченный код. Повторите или измените номер."); break;
            case "password_error": message = tr("Incorrect password.", "Неверный пароль."); break;
            case "signup": message = tr("Create an account in the official Telegram app first.", "Сначала создайте аккаунт в официальном Telegram."); break;
            case "restart": message = tr("Start sign-in again.", "Начните вход заново."); break;
            default: message = tr("Request failed. Check your connection and try again.", "Запрос не выполнен. Проверьте соединение и повторите.");
        }
        if (authStatus != null) authStatus.setText(message);
    }
    private void openAuth() {
        showAuth("phone");
        authInput.setEnabled(false); authButton.setEnabled(false);
        requestAuth(0, "");
    }
    @Override public void onBackPressed() {
        if (busy) return;
        if (authVisible && !"ready".equals(authStage)) {
            authVisible = false;
            getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
            setContentView(scroll); scroll.requestApplyInsets(); applyTheme();
        } else { super.onBackPressed(); }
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
                    openAuth();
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
