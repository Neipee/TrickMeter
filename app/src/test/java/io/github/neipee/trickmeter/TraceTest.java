package io.github.neipee.trickmeter;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class TraceTest {
    private static final long MS = Motion.MS;
    private static final long SECOND = 1_000 * MS;
    private static final double TURN = Motion.REVOLUTION;
    private static final Motion.Sample BIAS = sample(0, 0.045, -0.035, 0.015);
    private static int passed;

    public static void main(String[] args) {
        expect("un tour +Y", trace(0, 1, 0, 0), Motion.Verdict.FIGURE, 1, 1, 1);
        expect("deux tours -Y bruités", trace(0, -2, 0, 0.09), Motion.Verdict.FIGURE, 1, -2, 2);
        expect("un tour -X", trace(-1, 0, 0, 0), Motion.Verdict.FIGURE, 0, -1, 1);
        expect("deux tours +Z", trace(0, 0, 2, 0), Motion.Verdict.FIGURE, 2, 2, 2);
        expect("immobile avec bruit", trace(0, 0, 0, 0.08), Motion.Verdict.NO_ROTATION, -1, 0, 0);
        expect("rotation partielle", trace(0, 0, 0.74, 0), Motion.Verdict.PARTIAL, 2, 0.74, 0);
        expect("fraction au-delà d’un tour", trace(0, 0, 1.65, 0), Motion.Verdict.FIGURE, 2, 1.65, 1);
        expect("axes mixtes", trace(0.9, 1, 0.15, 0), Motion.Verdict.AMBIGUOUS, -1, 0, 0);
        expect("inversion de sens", reversal(), Motion.Verdict.AMBIGUOUS, -1, 0, 0);
        expect("axe dominant malgré une petite dérive", trace(0.07, 1, -0.05, 0.02), Motion.Verdict.FIGURE, 1, 1, 1);
        List<Motion.Sample> gap = trace(0, 1, 0, 0);
        gap.removeIf(point -> point.time() >= 400 * MS && point.time() <= 570 * MS);
        expect("trou gyroscopique", gap, Motion.Verdict.INCOMPLETE, -1, 0, 0);
        verify("mesure saturée", Motion.measure(trace(0, 2, 0, 0), 0, SECOND, false, 12.57),
                Motion.Verdict.INCOMPLETE, -1, 0, 0);
        verify("borne interpolée entre deux échantillons",
                Motion.measure(trace(0, 1, 0, 0), 3 * MS, 997 * MS, false, 34),
                Motion.Verdict.FIGURE, 1, 0.994, 1);
        held();
        toss();
        flightBoundaries();
        deadlines();
        System.out.println(passed + " scénarios synthétiques réussis.");
    }

    private static List<Motion.Sample> trace(double x, double y, double z, double noise) {
        Random random = new Random(18052026);
        List<Motion.Sample> samples = new ArrayList<>();
        for (long time = 0; time <= SECOND; time += 10 * MS) {
            samples.add(sample(time, x * TURN + noise * random.nextGaussian(),
                    y * TURN + noise * random.nextGaussian(), z * TURN + noise * random.nextGaussian()));
        }
        return samples;
    }

    private static List<Motion.Sample> reversal() {
        List<Motion.Sample> samples = new ArrayList<>();
        for (int time = 0; time <= 1000; time += 10) {
            samples.add(sample(time * MS, 0, (time < 500 ? 2 : -2) * TURN, 0));
        }
        return samples;
    }

    private static void held() {
        Attempt attempt = new Attempt(Attempt.Mode.HELD, 0, 34);
        for (int time = 0; time <= 900; time += 10) {
            gyro(attempt, time, time <= 170 ? 0.3 : 0);
        }
        check("calibration réinitialisée si le téléphone bouge", attempt.phase == Attempt.Phase.RECORDING);
        for (int time = 910; time <= 2570; time += 10) {
            gyro(attempt, time, time <= 1900 ? TURN : 0);
        }
        verify("tenu avec biais et arrêt automatique", attempt.result, Motion.Verdict.FIGURE, 1, 1, 1);

        Attempt zero = new Attempt(Attempt.Mode.HELD, 0, 34);
        calibrate(zero);
        zero.stopHeld(800 * MS);
        verify("arrêt manuel sans mouvement", zero.result, Motion.Verdict.NO_ROTATION, -1, 0, 0);
    }

    private static void toss() {
        Attempt attempt = new Attempt(Attempt.Mode.TOSS, 0, 34);
        calibrate(attempt);
        check("lancer armé après calibration", attempt.phase == Attempt.Phase.ARMED);
        for (int time = 810; time <= 2050; time += 10) {
            boolean airborne = time >= 1000 && time < 1900;
            attempt.accelerometer(sample(time * MS, 0, 0, (airborne ? 0.19 : 1) * Motion.GRAVITY));
            double angularSpeed = time >= 1000 && time <= 1900 ? 2 * TURN / 0.9 : -16;
            gyro(attempt, time, angularSpeed);
        }
        verify("lancer deux tours, rotation hors vol exclue", attempt.result,
                Motion.Verdict.FIGURE, 1, 2, 2);
    }

    private static void flightBoundaries() {
        Motion.Flight flight = new Motion.Flight();
        for (int time = 0; time <= 270; time += 10) {
            double g = (time < 30 || (time >= 70 && time < 230)) ? 0.18 : 1.0;
            if (time == 180) {
                g = 0.72;
            }
            flight.add(sample(time * MS, 0, 0, g * Motion.GRAVITY));
        }
        check("chute et réception rétrodatées malgré des pics brefs", flight.start == 70 * MS && flight.end == 230 * MS);
        Motion.Flight dropped = new Motion.Flight();
        for (int time = 0; time <= 50; time += 10) {
            dropped.add(sample(time * MS, 0, 0, 0));
        }
        dropped.add(sample(180 * MS, 0, 0, 1.8 * Motion.GRAVITY));
        check("trou accélérométrique et réception forte", dropped.gap && dropped.end == 180 * MS);
    }

    private static void deadlines() {
        Attempt stillMoving = new Attempt(Attempt.Mode.HELD, 0, 34);
        stillMoving.tick(8_000 * MS);
        check("délai de calibration", stillMoving.failure == Attempt.Failure.CALIBRATION_TIMEOUT);
        Attempt noFlight = new Attempt(Attempt.Mode.TOSS, 0, 34);
        calibrate(noFlight);
        noFlight.tick(11_000 * MS);
        check("aucun vol détecté", noFlight.failure == Attempt.Failure.NO_FLIGHT);
        Attempt noLanding = new Attempt(Attempt.Mode.TOSS, 0, 34);
        calibrate(noLanding);
        for (int time = 810; time <= 900; time += 10) {
            noLanding.accelerometer(sample(time * MS, 0, 0, 0));
            gyro(noLanding, time, TURN);
        }
        noLanding.tick(3_500 * MS);
        check("aucune réception détectée", noLanding.failure == Attempt.Failure.NO_LANDING);
    }

    private static void calibrate(Attempt attempt) {
        for (int time = 0; time <= 800; time += 10) {
            attempt.accelerometer(sample(time * MS, 0, 0, Motion.GRAVITY));
            gyro(attempt, time, 0);
        }
    }

    private static void gyro(Attempt attempt, int ms, double angularSpeed) {
        attempt.gyroscope(sample(ms * MS, BIAS.x(), BIAS.y() + angularSpeed, BIAS.z()));
    }

    private static Motion.Sample sample(long time, double x, double y, double z) {
        return new Motion.Sample(time, x, y, z);
    }

    private static void expect(String name, List<Motion.Sample> samples,
                               Motion.Verdict verdict, int axis, double turns, int full) {
        verify(name, Motion.measure(samples, 0, SECOND, false, 34), verdict, axis, turns, full);
    }

    private static void verify(String name, Motion.Result result,
                               Motion.Verdict verdict, int axis, double turns, int full) {
        check(name + " → " + result, result != null && result.verdict() == verdict && result.axis() == axis
                && Math.abs(result.turns() - turns) < 0.019 && result.fullTurns() == full);
    }

    private static void check(String name, boolean correct) {
        if (!correct) {
            throw new AssertionError(name);
        }
        passed++;
        System.out.println("OK " + name);
    }
}
