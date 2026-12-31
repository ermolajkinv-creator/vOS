package org.vos.home;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.OvershootInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.EditText;
import android.widget.GridView;

/** Motion on the launcher side. Android owns the actual app window transition. */
final class HomeMotion {
    private static final Interpolator SETTLE = new OvershootInterpolator(1.35f);
    private static final Interpolator PRESS = new PathInterpolator(.18f,.76f,.24f,1f);
    private static final Interpolator REVEAL = new OvershootInterpolator(.88f);
    private final View home, drawer;
    private final EditText search;
    private final GridView grid;
    private final float density;
    private float openness;
    private ValueAnimator transition;

    HomeMotion(View home, View drawer, EditText search, GridView grid) {
        this.home = home;
        this.drawer = drawer;
        this.search = search;
        this.grid = grid;
        density = home.getResources().getDisplayMetrics().density;
    }

    private static boolean enabled() { return ValueAnimator.areAnimatorsEnabled(); }

    // One position controls both surfaces. A fast Back or a second swipe takes
    // over from the frame on screen, even during the first transition.
    void drawer(boolean opening) {
        cancel();
        float end = opening ? 1f : 0f;
        home.setVisibility(View.VISIBLE);
        drawer.setVisibility(View.VISIBLE);
        if (!enabled() || Math.abs(end-openness) < .001f) {
            finish(opening);
            return;
        }
        render(openness);
        ValueAnimator next = ValueAnimator.ofFloat(openness, end);
        transition = next;
        next.setDuration(Math.round((opening ? 370 : 330) * Math.max(.45f, Math.abs(end-openness))));
        next.setInterpolator(REVEAL);
        next.addUpdateListener(a -> {
            render((float)a.getAnimatedValue());
            // Transparent views still receive touches. Release the outgoing
            // surface as soon as the spring crosses its target.
            if (opening && openness >= 1f) home.setVisibility(View.INVISIBLE);
            if (!opening && openness <= 0f) drawer.setVisibility(View.INVISIBLE);
        });
        next.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator a) {
                if (a == transition) {
                    transition = null;
                    finish(opening);
                }
            }
        });
        next.start();
    }

    void cancel() {
        ValueAnimator previous = transition;
        transition = null;
        if (previous != null) previous.cancel();
    }

    private void render(float position) {
        openness = position;
        float t = Math.max(0, Math.min(1, position));
        float zoom = 1f - .063f * position;
        home.setScaleX(zoom);
        home.setScaleY(zoom);
        home.setTranslationY(-density * 18 * position);
        home.setAlpha(Math.max(0, 1f - 1.22f*t));
        drawer.setAlpha(Math.min(1f, 1.16f*t));
        drawer.setTranslationY(density * 64 * (1f-t));
        search.setTranslationY(density * 18 * (1f-position));
        grid.setTranslationY(density * 46 * (1f-position));
        float gridScale = .964f + .036f * position;
        grid.setScaleX(gridScale);
        grid.setScaleY(gridScale);
    }

    private void finish(boolean opening) {
        render(opening ? 1f : 0f);
        home.setVisibility(opening ? View.INVISIBLE : View.VISIBLE);
        drawer.setVisibility(opening ? View.VISIBLE : View.GONE);
        if (!opening) {
            search.setText("");
            grid.setSelection(0);
        }
    }

    static Bundle launchOptions(View icon) {
        if (!enabled() || icon == null || !icon.isShown() || icon.getWidth() == 0) return null;
        return ActivityOptions.makeScaleUpAnimation(
                icon, 0, 0, icon.getWidth(), icon.getHeight()).toBundle();
    }

    private static void transform(View v, float sx, float sy, float dx, float dy, int ms,
            Interpolator curve) {
        v.animate().cancel();
        if (!enabled()) {
            v.setScaleX(1f);
            v.setScaleY(1f);
            v.setTranslationX(0f);
            v.setTranslationY(0f);
            return;
        }
        v.animate().scaleX(sx).scaleY(sy).translationX(dx).translationY(dy)
                .setDuration(ms).setInterpolator(curve).start();
    }

    static void settle(View target) {
        transform(target,1f,1f,0f,0f,290,SETTLE);
    }

    static void scale(View target, float factor) {
        transform(target,factor,factor,0,0,100,PRESS);
    }

    static void feedback(View button) {
        button.setOnTouchListener((v,e) -> {
            int action = e.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) scale(v,.93f);
            else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) settle(v);
            return false;
        });
    }

    void dockPress(View dock, View cell) {
        // The entire tray responds a little, the selected icon much more.
        float distance = cell.getLeft() + cell.getWidth()*.5f - dock.getWidth()*.5f;
        transform(dock, .987f,.957f,.013f*distance,1.3f*density,105,PRESS);
    }

    void enter(View v, float offsetDp, float zoom, int duration) {
        if (!enabled() || v.getVisibility() != View.VISIBLE) return;
        v.animate().cancel();
        v.setTranslationY(offsetDp*density);
        v.setScaleX(zoom);
        v.setScaleY(zoom);
        transform(v,1,1,0,0,duration,REVEAL);
    }
}
