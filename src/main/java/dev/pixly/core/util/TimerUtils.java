package dev.pixly.core.util;

/**
 * Simple rolling timer and rate limiter for throttled parsing & profiling metrics.
 */
public final class TimerUtils {
    private TimerUtils() {
    }

    public static final class IntervalLimiter {
        private final long intervalMs;
        private long lastRunMs;

        public IntervalLimiter(long intervalMs) {
            this.intervalMs = intervalMs;
        }

        public boolean ready() {
            long now = System.currentTimeMillis();
            if (now - lastRunMs >= intervalMs) {
                lastRunMs = now;
                return true;
            }
            return false;
        }

        public void reset() {
            lastRunMs = 0L;
        }
    }

    public static final class RollingAverage {
        private final double[] samples;
        private int index;
        private int count;

        public RollingAverage(int capacity) {
            this.samples = new double[Math.max(1, capacity)];
        }

        public void add(double value) {
            samples[index] = value;
            index = (index + 1) % samples.length;
            if (count < samples.length) {
                count++;
            }
        }

        public double average() {
            if (count == 0) {
                return 0.0;
            }
            double sum = 0.0;
            for (int i = 0; i < count; i++) {
                sum += samples[i];
            }
            return sum / count;
        }

        public double last() {
            if (count == 0) {
                return 0.0;
            }
            int prev = (index - 1 + samples.length) % samples.length;
            return samples[prev];
        }
    }
}
