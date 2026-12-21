package app.mobilkrofon;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.Arrays;

/** Audio history and the rolling last line of a partial recognition result. */
public final class MotionViews {
    private MotionViews() {}

    public static class Wave extends View {
        private static final int STEP_MS = 24;
        private final float[] history = new float[32];
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path curve = new Path();
        private final float dp;
        private boolean active, compact, visible;
        private float input, envelope, phase;
        private long lastInput, lastTick;
        private int head;

        public Wave(Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            ink.setStyle(Paint.Style.STROKE);
            ink.setStrokeCap(Paint.Cap.ROUND);
            ink.setStrokeJoin(Paint.Join.ROUND);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        public void setCompact(boolean value) {
            if (compact == value) return;
            compact = value;
            invalidate();
        }

        public void setActive(boolean value) {
            if (active == value) return;
            active = value;
            reset();
            invalidate();
        }

        private void reset() {
            input = envelope = phase = 0;
            lastTick = lastInput = 0;
            Arrays.fill(history, 0);
        }

        public void setLevel(float rms) {
            if (!active || !visible || !Float.isFinite(rms)) return;
            input = Math.min(1f, Math.max(0f, rms));
            lastInput = SystemClock.uptimeMillis();
            if (!ValueAnimator.areAnimatorsEnabled()) invalidate();
        }

        @Override public void onVisibilityAggregated(boolean value) {
            super.onVisibilityAggregated(value);
            visible = value;
            if (!visible) reset();
            else invalidate();
        }

        @Override protected void onDetachedFromWindow() {
            visible = false;
            reset();
            super.onDetachedFromWindow();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w > 0) ink.setShader(new LinearGradient(0, 0, w, 0,
                    new int[]{0x00FF623D, 0xFFFF623D, 0xFFFF9670, 0xFFFF623D, 0x00FF623D},
                    new float[]{0, .17f, .5f, .83f, 1}, Shader.TileMode.CLAMP));
        }

        // A fixed time step keeps the propagation speed independent of display refresh rate.
        private float advance(long now) {
            if (lastTick == 0 || now - lastTick > 800) {
                Arrays.fill(history, 0);
                envelope = 0;
                lastTick = now - STEP_MS;
            }
            while (lastTick + STEP_MS <= now) {
                lastTick += STEP_MS;
                float target = lastTick - lastInput < 140 ? input : 0;
                envelope += (target - envelope) * (target > envelope ? .68f : .19f);
                head = (head + 1) % history.length;
                history[head] = (float) Math.sqrt(envelope);
            }
            return (now - lastTick) / (float) STEP_MS;
        }

        private float sample(float age) {
            int index = (int) age;
            int i = (head - index + history.length) % history.length;
            float older = history[(i + history.length - 1) % history.length];
            float mix = age - index;
            return history[i] + (older - history[i]) * mix;
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!visible || !active) return;
            float cx = getWidth() * .5f, cy = getHeight() * .5f;
            float gap = compact ? 0 : Math.min(52 * dp, cx * .65f);
            float span = cx - gap;
            if (span <= 0 || cy <= 0) return;
            boolean animate = ValueAnimator.areAnimatorsEnabled();
            long now = SystemClock.uptimeMillis();
            float fraction = advance(now);
            if (animate) phase = (now % 12000) * (float) (Math.PI * 2 / 12000);
            int count = Math.max(24, (int) (span / (1.3f * dp)));
            for (int layer = 2; layer >= 0; layer--) {
                curve.rewind();
                for (int side = -1; side <= 1; side += 2) {
                    for (int i = 0; i <= count; i++) {
                        float u = (side < 0 ? count - i : i) / (float) count;
                        float x = cx + side * (gap + u * span);
                        // Ease the distance near the compact view's join so its tangent is flat.
                        float d = compact ? u * u * 1.11f / (u + .11f) : u;
                        float age = d * (compact ? 14 : 24);
                        float level = sample(age + 1 - fraction);
                        float taper = 1 - d * d;
                        float breath = .07f + .022f * (float) Math.sin(phase * 4 - d * 4);
                        float gain = breath + .9f * level;
                        float angle = age * .61f - phase * 14 + layer * 1.65f + side * d * .9f;
                        // The phase travels outwards at the same rate as the sampled envelope.
                        float y = .63f * (float) Math.sin(angle)
                                + .24f * (float) Math.sin(2.1f * age * .61f - phase * 29 + layer)
                                + .13f * (float) Math.sin(3.4f * angle + phase * 12.6f);
                        y = cy + cy * taper * gain * y * (1 - .17f * layer);
                        if (i == 0 && (side < 0 || !compact)) curve.moveTo(x, y);
                        else curve.lineTo(x, y);
                    }
                }
                ink.setStrokeWidth(dp * (layer == 0 ? (compact ? 1.55f : 2.05f) : 1.1f));
                ink.setAlpha(layer == 0 ? 255 : layer == 1 ? 134 : 73);
                canvas.drawPath(curve, ink);
            }
            if (animate) postInvalidateOnAnimation();
        }
    }

    public static class Captions extends View {
        private static final int MAX_WORDS = 5;
        private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        private final ArrayList<Word> words = new ArrayList<>();
        private final float dp, space;
        private String text = "";
        private boolean visible;

        public Captions(Context c) {
            super(c);
            dp = getResources().getDisplayMetrics().density;
            ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            ink.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 19,
                    getResources().getDisplayMetrics()));
            ink.setColor(0xFFF4F1EB);
            space = ink.measureText(" ");
        }

        public void setText(String value) {
            String next = value == null ? "" : value.trim();
            if (text.equals(next)) return;
            text = next;
            layoutWords();
        }

        public void clear() {
            text = "";
            words.clear();
            setContentDescription(null);
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            words.clear();
            layoutWords();
        }

        @Override public void onVisibilityAggregated(boolean value) {
            super.onVisibilityAggregated(value);
            visible = value;
            if (value) invalidate();
        }

        private void layoutWords() {
            float available = getWidth() - getPaddingLeft() - getPaddingRight() - 8 * dp;
            if (available <= 0) return;
            ArrayList<String> line = new ArrayList<>(MAX_WORDS);
            float width = 0;
            int end = text.length();
            while (end > 0 && line.size() < MAX_WORDS) {
                int start = end;
                while (start > 0 && !Character.isWhitespace(text.charAt(start - 1))) start--;
                String s = text.substring(start, end);
                if (line.isEmpty()) {
                    s = TextUtils.ellipsize(s, ink,
                            available, TextUtils.TruncateAt.END).toString();
                }
                float extra = ink.measureText(s) + (line.isEmpty() ? 0 : space);
                if (width + extra > available || s.isEmpty()) break;
                line.add(0, s);
                width += extra;
                end = start;
                while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) end--;
            }
            setContentDescription(line.isEmpty() ? null : TextUtils.join(" ", line));
            long now = SystemClock.uptimeMillis();
            ArrayList<Word> old = new ArrayList<>(MAX_WORDS);
            for (Word word : words) if (!word.exiting) old.add(word);
            // A hidden second mode never runs onDraw to remove its outgoing words.
            for(int i=words.size()-1;i>=0;i--){
                Word w=words.get(i);
                if(w.exiting&&(!visible||w.progress(now)>=1))words.remove(i);
            }
            // Match the previous suffix to the next prefix. A recognizer can also
            // rewrite the unfinished last word, in which case its position is reused.
            int shift = 0;
            int best = 0;
            for (int i = 0; i < old.size(); i++) {
                int matches = 0;
                while (matches < line.size() && i + matches < old.size()
                        && old.get(i + matches).label.equalsIgnoreCase(line.get(matches))) {
                    matches++;
                }
                if (matches > best) {
                    shift = i;
                    best = matches;
                }
            }
            float x = getPaddingLeft() + 4 * dp + (available - width) / 2;
            for (int i = 0; i < line.size(); i++) {
                String label = line.get(i);
                if (shift + i < old.size()) {
                    Word w = old.get(shift + i);
                    w.label = label;
                    w.move(x, false, now);
                } else {
                    words.add(new Word(label, x, now, 14 * dp));
                }
                x += ink.measureText(label) + space;
            }
            for (int i = 0; i < old.size(); i++) {
                Word w = old.get(i);
                if (i < shift || i >= shift + line.size()) w.move(w.target - 24 * dp, true, now);
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            if (!visible) return;
            long now = SystemClock.uptimeMillis();
            boolean animate = ValueAnimator.areAnimatorsEnabled();
            boolean moving = false;
            float baseline = (getHeight() - ink.ascent() - ink.descent()) * .5f;
            for (int i = words.size() - 1; i >= 0; i--) {
                Word w = words.get(i);
                float p = animate ? w.progress(now) : 1;
                if (w.exiting && p >= 1) {
                    words.remove(i);
                    continue;
                }
                moving |= p < 1;
                ink.setAlpha(Math.round(255 * w.alpha(p)));
                canvas.drawText(w.label, w.left(p), baseline, ink);
            }
            if (moving) postInvalidateOnAnimation();
        }

        private static final class Word {
            String label;
            float origin, target, opacity;
            long since;
            boolean exiting;

            Word(String label, float x, long now, float offset) {
                this.label = label;
                origin = x + offset;
                target = x;
                since = now;
            }

            float progress(long now) {
                float remaining = Math.max(0f, 1 - (now - since) / (exiting ? 135f : 210f));
                return 1 - remaining * remaining * remaining;
            }

            float left(float p) { return origin + (target - origin) * p; }
            float alpha(float p) { return opacity + ((exiting ? 0 : 1) - opacity) * p; }

            void move(float x, boolean exit, long now) {
                if (target == x && exiting == exit) return;
                float p = progress(now);
                origin = left(p);
                opacity = alpha(p);
                target = x;
                exiting = exit;
                since = now;
            }
        }
    }
}
