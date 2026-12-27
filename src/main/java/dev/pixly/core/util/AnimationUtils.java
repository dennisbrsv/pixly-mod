package dev.pixly.core.util;

/**
 * Frame-rate independent easing, exponential smoothing, and spring helpers.
 */
public final class AnimationUtils {
    private AnimationUtils() {
    }

    public static float approach(float current, float target, float speed, float dtSeconds) {
        if (Math.abs(target - current) < 0.0005f) {
            return target;
        }
        float factor = 1f - (float) Math.exp(-Math.max(0.1f, speed) * Math.max(0f, Math.min(0.1f, dtSeconds)));
        return current + (target - current) * factor;
    }

    public static double approach(double current, double target, double speed, double dtSeconds) {
        if (Math.abs(target - current) < 0.0005) {
            return target;
        }
        double factor = 1.0 - Math.exp(-Math.max(0.1, speed) * Math.max(0.0, Math.min(0.1, dtSeconds)));
        return current + (target - current) * factor;
    }

    public static float easeOutCubic(float t) {
        float x = ColorUtils.clampF(t);
        float inv = 1f - x;
        return 1f - inv * inv * inv;
    }

    public static float easeOutQuint(float t) {
        float x = ColorUtils.clampF(t);
        float inv = 1f - x;
        return 1f - inv * inv * inv * inv * inv;
    }

    public static float easeOutBack(float t) {
        float x = ColorUtils.clampF(t);
        float c1 = 1.70158f;
        float c3 = c1 + 1f;
        float p = x - 1f;
        return 1f + c3 * p * p * p + c1 * p * p;
    }

    public static float smoothStep(float t) {
        float x = ColorUtils.clampF(t);
        return x * x * (3f - 2f * x);
    }

    public static float pulse(double timeSeconds, double frequencyHz) {
        return 0.5f + 0.5f * (float) Math.sin(timeSeconds * frequencyHz * Math.PI * 2.0);
    }
}
