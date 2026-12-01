package io.github.neipee.trickmeter;

import java.util.ArrayList;
import java.util.List;

final class Attempt {
    enum Mode { HELD, TOSS }
    enum Phase { CALIBRATING, ARMED, RECORDING, DONE }
    enum Failure { CALIBRATION_TIMEOUT, NO_FLIGHT, NO_LANDING }

    final Mode mode;
    Phase phase = Phase.CALIBRATING;
    Motion.Result result;
    Failure failure;

    private final long requested;
    private final double gyroRange;
    private final Motion.Calibration calibration = new Motion.Calibration();
    private final Motion.Flight flight = new Motion.Flight();
    private final List<Motion.Sample> gyro = new ArrayList<>();
    private Motion.Sample bias;
    private Motion.Sample acceleration;
    private long ready;
    private long stillSince = -1;
    private boolean moved;

    Attempt(Mode mode, long requested, double gyroRange) {
        this.mode = mode;
        this.requested = requested;
        this.gyroRange = gyroRange;
    }

    void accelerometer(Motion.Sample sample) {
        if (phase == Phase.DONE || sample.time() < requested
                || (acceleration != null && sample.time() <= acceleration.time())) {
            return;
        }
        acceleration = sample;
        if (mode == Mode.TOSS && bias != null && sample.time() > ready) {
            flight.add(sample);
            if (flight.start >= 0) {
                phase = Phase.RECORDING;
            }
            finishFlight(false);
        }
    }

    void gyroscope(Motion.Sample sample) {
        if (phase == Phase.DONE || sample.time() < requested) {
            return;
        }
        if (bias == null) {
            boolean stable = mode == Mode.HELD || (acceleration != null
                    && Math.abs(sample.time() - acceleration.time()) <= 100 * Motion.MS
                    && Math.abs(acceleration.norm() - Motion.GRAVITY) < 0.18 * Motion.GRAVITY);
            bias = calibration.add(sample, stable);
            if (bias != null) {
                ready = sample.time();
                gyro.add(sample.minus(bias));
                phase = mode == Mode.TOSS ? Phase.ARMED : Phase.RECORDING;
            }
            return;
        }
        long previous = gyro.get(gyro.size() - 1).time();
        if (sample.time() <= previous) {
            return;
        }
        Motion.Sample corrected = sample.minus(bias);
        gyro.add(corrected);
        if (mode == Mode.TOSS) {
            finishFlight(false);
            return;
        }
        if (corrected.norm() >= Motion.STILL) {
            stillSince = -1;
            moved |= corrected.norm() >= 0.5;
        } else if (moved) {
            if (stillSince < 0 || sample.time() - previous > 85 * Motion.MS) {
                stillSince = sample.time();
            }
            if (sample.time() - stillSince >= 650 * Motion.MS) {
                finish(ready, stillSince, false);
            }
        }
    }

    void stopHeld(long now) {
        if (mode == Mode.HELD && phase == Phase.RECORDING) {
            long lastGyro = gyro.get(gyro.size() - 1).time();
            finish(ready, lastGyro, now - lastGyro > 100 * Motion.MS);
        }
    }

    void tick(long now) {
        if (phase == Phase.CALIBRATING && now - requested >= 8_000 * Motion.MS) {
            fail(Failure.CALIBRATION_TIMEOUT);
        } else if (phase == Phase.ARMED && now - ready >= 10_000 * Motion.MS) {
            fail(Failure.NO_FLIGHT);
        } else if (phase == Phase.RECORDING && mode == Mode.TOSS) {
            if (flight.end >= 0 && now - flight.end > 220 * Motion.MS) {
                finishFlight(true);
            } else if (now - flight.start > 2_500 * Motion.MS) {
                fail(Failure.NO_LANDING);
            }
        } else if (phase == Phase.RECORDING && now - ready >= 15_000 * Motion.MS) {
            stopHeld(now);
        }
    }

    private void finishFlight(boolean waited) {
        if (flight.end >= 0 && (waited || gyro.get(gyro.size() - 1).time() >= flight.end)) {
            finish(flight.start, flight.end, flight.gap || flight.end - flight.start < 100 * Motion.MS);
        }
    }

    private void finish(long start, long end, boolean unreliable) {
        result = Motion.measure(gyro, start, end, unreliable, gyroRange);
        phase = Phase.DONE;
    }

    private void fail(Failure reason) {
        failure = reason;
        phase = Phase.DONE;
    }
}
