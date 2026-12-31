package org.vos.studio;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Opaque RGB picker. Changes are local until confirmation. */
public final class ColorPicker {
    private final float[] hsv = new float[3];
    private final Context ctx;
    private final TextView sample;
    private final EditText hex;
    private final Pad field, hue;
    private final AlertDialog dialog;
    private int color;
    private boolean syncing;

    public static void show(Context owner, String title, int initialArgb, IntConsumer onAccept) {
        new ColorPicker(owner, title, initialArgb, onAccept);
    }

    private ColorPicker(Context owner, String title, int initialArgb, IntConsumer onAccept) {
        AlertDialog.Builder builder = new AlertDialog.Builder(owner);
        ctx = builder.getContext();
        ScrollView scroll = new ScrollView(ctx);
        LinearLayout body = new LinearLayout(ctx);
        body.setPadding(dp(16), dp(8), dp(16), dp(4));
        body.setOrientation(LinearLayout.VERTICAL);
        body.setFocusableInTouchMode(true);
        scroll.addView(body);

        LinearLayout row = new LinearLayout(ctx);
        row.setPadding(dp(7), 0, dp(7), dp(8));
        TextView original = new TextView(ctx);
        sample = new TextView(ctx);
        row.addView(original, new LinearLayout.LayoutParams(0, -1, 1));
        row.addView(new Space(ctx), dp(10), 1);
        row.addView(sample, new LinearLayout.LayoutParams(0, -1, 1));
        body.addView(row, -1, dp(56));
        final int initial = initialArgb | 0xff000000;
        swatch(original, "Было", initial);
        original.setOnClickListener(v -> {
            Color.colorToHSV(initial, hsv);
            update(initial, true);
        });
        field = new Pad(false);
        hue = new Pad(true);
        body.addView(field, -1, dp(168));
        body.addView(hue, -1, dp(48));

        hex = new EditText(ctx);
        hex.setSingleLine();
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setTypeface(Typeface.MONOSPACE);
        hex.setHint("#RRGGBB");
        hex.setContentDescription("Цвет в формате HEX");
        hex.setSelectAllOnFocus(true);
        hex.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        body.addView(hex, -1, -2);
        body.requestFocus();
        dialog = builder.setTitle(title).setView(scroll).setNegativeButton("Отмена", null)
                .setPositiveButton("Готово", (d, which) -> onAccept.accept(color)).create();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        dialog.show();
        Color.colorToHSV(initial, hsv);
        update(initial, true);
        hex.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {}
            public void afterTextChanged(Editable s) {
                if (syncing) return;
                String value = s.toString().trim();
                if (value.startsWith("#")) value = value.substring(1);
                if (!value.matches("[0-9a-fA-F]{6}")) {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
                    hex.setError("Нужно 6 символов от 0 до 9 или от A до F");
                    return;
                }
                int rgb = 0xff000000 | Integer.parseInt(value, 16);
                float lastHue = hsv[0];
                Color.colorToHSV(rgb, hsv);
                if (hsv[1] == 0) hsv[0] = lastHue;
                update(rgb, false);
            }
        });
        hex.setOnEditorActionListener((v, id, key) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            Button done = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (done.isEnabled()) done.performClick();
            return true;
        });
    }

    private int dp(int n) { return Math.round(n * ctx.getResources().getDisplayMetrics().density); }
    private String format(int rgb) { return String.format(Locale.ROOT, "#%06X", rgb & 0xffffff); }

    private void swatch(TextView view, String caption, int rgb) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(rgb);
        bg.setStroke(dp(1), 0x44ffffff);
        view.setBackground(bg);
        view.setTextColor(Color.luminance(rgb) > .18 ? Color.BLACK : Color.WHITE);
        view.setGravity(Gravity.CENTER);
        view.setText(caption);
        view.setContentDescription(caption + " " + format(rgb));
    }

    private void update(int rgb, boolean writeHex) {
        color = rgb;
        swatch(sample, "Стало", color);
        if (writeHex) {
            syncing = true;
            hex.setText(format(color));
            hex.setSelection(hex.length());
            syncing = false;
        }
        hex.setError(null);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
        hue.invalidate();
        field.invalidate();
    }

    private final class Pad extends View {
        private final boolean rainbow;
        private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF area = new RectF();
        private Shader base, shade;
        private float cachedHue = -1;

        Pad(boolean rainbow) {
            super(ctx);
            this.rainbow = rainbow;
            setContentDescription(rainbow ? "Оттенок" : "Насыщенность и яркость");
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            float inset = dp(10), top = rainbow ? h / 2f - dp(7) : inset;
            area.set(inset, top, w - inset, h - top);
            if (rainbow) {
                int[] stops = {Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN,
                        Color.BLUE, Color.MAGENTA, Color.RED};
                base = new LinearGradient(area.left, 0, area.right, 0, stops, null, Shader.TileMode.CLAMP);
            } else {
                shade = new LinearGradient(0, area.top, 0, area.bottom, Color.TRANSPARENT,
                        Color.BLACK, Shader.TileMode.CLAMP);
                cachedHue = -1;
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!rainbow && cachedHue != hsv[0]) {
                cachedHue = hsv[0];
                base = new LinearGradient(area.left, 0, area.right, 0, Color.WHITE,
                        Color.HSVToColor(new float[]{cachedHue, 1, 1}), Shader.TileMode.CLAMP);
            }
            brush.setStyle(Paint.Style.FILL);
            brush.setShader(base);
            canvas.drawRoundRect(area, dp(12), dp(12), brush);
            if (!rainbow) {
                brush.setShader(shade);
                canvas.drawRoundRect(area, dp(12), dp(12), brush);
            }
            brush.setShader(null);
            float x = area.left + area.width() * (rainbow ? hsv[0] / 360 : hsv[1]);
            float y = rainbow ? area.centerY() : area.bottom - hsv[2] * area.height();
            brush.setStyle(Paint.Style.STROKE);
            brush.setColor(0x99000000);
            brush.setStrokeWidth(dp(4));
            canvas.drawCircle(x, y, dp(8), brush);
            brush.setColor(Color.WHITE);
            brush.setStrokeWidth(dp(2));
            canvas.drawCircle(x, y, dp(8), brush);
        }

        private float unit(float x) { return Math.max(0, Math.min(1, x)); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) getParent().requestDisallowInterceptTouchEvent(true);
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP)
                getParent().requestDisallowInterceptTouchEvent(false);
            if (action == MotionEvent.ACTION_CANCEL) return true;
            float x = unit((event.getX() - area.left) / area.width());
            if (rainbow) hsv[0] = 359.999f * x;
            else {
                hsv[1] = x;
                hsv[2] = unit((area.bottom - event.getY()) / area.height());
            }
            update(Color.HSVToColor(hsv), true);
            if (action == MotionEvent.ACTION_UP) performClick();
            return true;
        }

        @Override public boolean performClick() {
            super.performClick();
            return true;
        }
    }
}
