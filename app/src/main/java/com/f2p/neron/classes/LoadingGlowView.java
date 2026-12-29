package com.f2p.neron.classes;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/**
 * Page-loading indicator: a soft glow rising from the bottom edge of the screen
 * instead of a progress line. It spreads from the center as the page loads and
 * fades out when loading ends. Neron brand violet #796BFC.
 */
public class LoadingGlowView extends View {

    private static final float MIN_SPREAD = 0.25f;
    private static final int BRAND = 0x796BFC;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float spread = MIN_SPREAD;
    private ValueAnimator spreadAnimator;
    private boolean loading = false;

    public LoadingGlowView(Context context) {
        super(context);
        init();
    }

    public LoadingGlowView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        setAlpha(0f);
        setVisibility(GONE);
    }

    /** 1..99 shows the glow at that progress; 0 or 100 fades it out. */
    public void setProgress(int progress) {
        if (progress <= 0 || progress >= 100) {
            if (loading) {
                loading = false;
                animateSpread(1f);
                animate().alpha(0f).setDuration(450).withEndAction(() -> {
                    if (!loading) {
                        setVisibility(GONE);
                        spread = MIN_SPREAD;
                    }
                }).start();
            }
            return;
        }
        if (!loading) {
            loading = true;
            spread = MIN_SPREAD;
            setVisibility(VISIBLE);
            animate().cancel();
            animate().alpha(1f).setDuration(250).start();
        }
        animateSpread(MIN_SPREAD + (1f - MIN_SPREAD) * progress / 100f);
    }

    private void animateSpread(float target) {
        if (spreadAnimator != null) {
            spreadAnimator.cancel();
        }
        spreadAnimator = ValueAnimator.ofFloat(spread, Math.max(spread, target));
        spreadAnimator.setDuration(350);
        spreadAnimator.setInterpolator(new DecelerateInterpolator());
        spreadAnimator.addUpdateListener(animation -> {
            spread = (float) animation.getAnimatedValue();
            invalidate();
        });
        spreadAnimator.start();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        // An ellipse centered on the bottom edge: radius `height` vertically,
        // half the width times `spread` horizontally.
        float radiusX = width * 0.6f * spread;
        int strong = BRAND | (0x99 << 24);
        int soft = BRAND | (0x40 << 24);
        paint.setShader(new RadialGradient(0, 0, height,
                new int[]{strong, soft, BRAND},
                new float[]{0f, 0.5f, 1f},
                Shader.TileMode.CLAMP));
        canvas.save();
        canvas.translate(width / 2f, height);
        canvas.scale(radiusX / height, 1f);
        canvas.drawCircle(0, 0, height, paint);
        canvas.restore();
    }
}
