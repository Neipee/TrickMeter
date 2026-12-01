package io.github.neipee.trickmeter;

import java.util.ArrayList;
import java.util.List;

/** Sensor processing shared by Android and the deterministic trace tests. */
final class Motion {
    static final long MS = 1_000_000L;
    static final double GRAVITY = 9.80665;
    static final double REVOLUTION = 2 * Math.PI;
    static final double STILL = 0.18;

    record Sample(long time, double x, double y, double z) {
        double norm() {
            return Math.sqrt(x * x + y * y + z * z);
        }

        Sample minus(Sample bias) {
            return new Sample(time, x - bias.x, y - bias.y, z - bias.z);
        }

        double axis(int index) {
            return switch (index) {
                case 0 -> x;
                case 1 -> y;
                default -> z;
            };
        }
    }

    static final class Calibration {
        private final List<Sample> samples = new ArrayList<>();

        Sample add(Sample sample, boolean accelerationStable) {
            if (!accelerationStable || sample.norm() > STILL
                    || (!samples.isEmpty() && sample.time - samples.get(samples.size() - 1).time > 100 * MS)) {
                samples.clear();
                return null;
            }
            if (!samples.isEmpty() && sample.time <= samples.get(samples.size() - 1).time) {
                return null;
            }
            samples.add(sample);
            if (sample.time - samples.get(0).time < 650 * MS || samples.size() < 12) {
                return null;
            }
            double x = 0;
            double y = 0;
            double z = 0;
            for (Sample value : samples) {
                x += value.x;
                y += value.y;
                z += value.z;
            }
            Sample bias = new Sample(sample.time, x / samples.size(), y / samples.size(), z / samples.size());
            for (Sample value : samples) {
                if (value.minus(bias).norm() > 0.10) {
                    samples.clear();
                    return null;
                }
            }
            return bias;
        }
    }

    static final class Flight {
        long start = -1;
        long end = -1;
        private long lowSince = -1;
        private long highSince = -1;
        private long last = -1;
        boolean gap;

        void add(Sample sample) {
            if (sample.time <= last || end >= 0) {
                return;
            }
            if (last >= 0 && sample.time - last > 85 * MS) {
                if (start >= 0) {
                    gap = true;
                }
                lowSince = -1;
                highSince = -1;
            }
            last = sample.time;
            double g = sample.norm() / GRAVITY;
            if (start < 0) {
                if (g >= 0.32) {
                    lowSince = -1;
                    return;
                }
                if (lowSince < 0) {
                    lowSince = sample.time;
                }
                if (sample.time - lowSince >= 45 * MS) {
                    start = lowSince;
                }
            } else if (g < 0.55) {
                highSince = -1;
            } else {
                if (highSince < 0) {
                    highSince = sample.time;
                }
                if (sample.time - highSince >= 30 * MS || g >= 1.65) {
                    end = highSince;
                }
            }
        }
    }

    enum Verdict { FIGURE, NO_ROTATION, PARTIAL, AMBIGUOUS, INCOMPLETE }

    record Result(Verdict verdict, int axis, double turns, int fullTurns) {}

    static Result measure(List<Sample> samples, long start, long end, boolean unreliable, double gyroRange) {
        double[] net = new double[3];
        double[] travel = new double[3];
        long covered = 0;
        for (int i = 1; i < samples.size(); i++) {
            Sample a = samples.get(i - 1);
            Sample b = samples.get(i);
            long delta = b.time - a.time;
            long from = Math.max(start, a.time);
            long to = Math.min(end, b.time);
            if (delta <= 0 || to <= from) {
                continue;
            }
            if (delta > 85 * MS) {
                unreliable = true;
                continue;
            }
            covered += to - from;
            double seconds = (to - from) / 1e9;
            for (int axis = 0; axis < 3; axis++) {
                double first = a.axis(axis);
                double last = b.axis(axis);
                if (Math.max(Math.abs(first), Math.abs(last)) >= 0.98 * gyroRange) {
                    unreliable = true;
                }
                double left = first + (last - first) * (from - a.time) / delta;
                double right = first + (last - first) * (to - a.time) / delta;
                net[axis] += (left + right) * 0.5 * seconds;
                double absolute = Math.abs(left) + Math.abs(right);
                if (left * right < 0) {
                    travel[axis] += (left * left + right * right) / (2 * absolute) * seconds;
                } else {
                    travel[axis] += absolute * 0.5 * seconds;
                }
            }
        }
        if (unreliable || end <= start || end - start - covered > 25 * MS || covered == 0) {
            return new Result(Verdict.INCOMPLETE, -1, 0, 0);
        }
        int dominant = 0;
        for (int axis = 1; axis < 3; axis++) {
            if (travel[axis] > travel[dominant]) {
                dominant = axis;
            }
        }
        double total = travel[0] + travel[1] + travel[2];
        if (total < REVOLUTION * 0.12) {
            return new Result(Verdict.NO_ROTATION, -1, 0, 0);
        }
        double turns = net[dominant] / REVOLUTION;
        if (travel[dominant] / total < 0.76 || Math.abs(net[dominant]) / travel[dominant] < 0.82) {
            return new Result(Verdict.AMBIGUOUS, -1, 0, 0);
        }
        // Eight degrees of tolerance cover the sensor window and ordinary integration error.
        int complete = (int) Math.floor(Math.abs(turns) + 8.0 / 360.0);
        return new Result(complete > 0 ? Verdict.FIGURE : Verdict.PARTIAL, dominant, turns, complete);
    }
}
