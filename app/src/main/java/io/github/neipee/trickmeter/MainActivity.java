package io.github.neipee.trickmeter;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public final class MainActivity extends Activity implements SensorEventListener {
    private static final int BACK = Color.rgb(16, 26, 32);
    private static final int PANEL = Color.rgb(25, 39, 45);
    private static final int BORDER = Color.rgb(54, 75, 79);
    private static final int INK = Color.rgb(245, 249, 246);
    private static final int MUTED = Color.rgb(177, 201, 199);
    private static final int LIME = Color.rgb(197, 247, 106);
    private static final int WARNING = Color.rgb(255, 207, 135);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (active()) {
                attempt.tick(SystemClock.elapsedRealtimeNanos());
                updatePhase();
                if (active()) {
                    handler.postDelayed(this, 100);
                }
            }
        }
    };

    private SensorManager sensors;
    private Sensor gyro;
    private Sensor accel;
    private Attempt.Mode mode = Attempt.Mode.HELD;
    private Attempt attempt;
    private Attempt.Phase shownPhase;
    private String notice;
    private boolean tossAcknowledged;
    private Button heldButton;
    private Button tossButton;
    private Button primary;
    private Button cancel;
    private TextView guidance;
    private TextView status;
    private TextView figure;
    private TextView detail;
    private TextView turns;
    private TextView multiplier;
    private Dial dial;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        sensors = getSystemService(SensorManager.class);
        gyro = sensors.getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        accel = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (saved != null && saved.getBoolean("toss") && accel != null) {
            mode = Attempt.Mode.TOSS;
        }
        if (saved != null && saved.getBoolean("finished")) {
            attempt = new Attempt(mode, 0, Double.POSITIVE_INFINITY);
            attempt.phase = Attempt.Phase.DONE;
            if (saved.containsKey("verdict")) {
                attempt.result = new Motion.Result(Motion.Verdict.valueOf(saved.getString("verdict")),
                        saved.getInt("axis"), saved.getDouble("turns"), saved.getInt("fullTurns"));
            } else if (saved.containsKey("failure")) {
                attempt.failure = Attempt.Failure.valueOf(saved.getString("failure"));
            }
        }
        createScreen();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("toss", mode == Attempt.Mode.TOSS);
        if (attempt != null && attempt.phase == Attempt.Phase.DONE) {
            out.putBoolean("finished", true);
            Motion.Result result = attempt.result;
            if (result != null) {
                out.putString("verdict", result.verdict().name());
                out.putInt("axis", result.axis());
                out.putDouble("turns", result.turns());
                out.putInt("fullTurns", result.fullTurns());
            } else if (attempt.failure != null) {
                out.putString("failure", attempt.failure.name());
            }
        }
    }

    private void createScreen() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(BACK);
        scroll.setClipToPadding(false);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });
        FrameLayout frame = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                getChildAt(0).getLayoutParams().width = Math.min(MeasureSpec.getSize(widthSpec), dp(520));
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        scroll.addView(frame);
        LinearLayout page = column();
        frame.addView(page, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        page.setPadding(dp(20), dp(18), dp(20), dp(22));

        TextView title = label("TrickMeter", 40, INK, true);
        title.setLetterSpacing(-0.035f);
        page.addView(title);

        LinearLayout modes = new LinearLayout(this);
        add(page, modes, 18);
        heldButton = button("Tenu", () -> select(Attempt.Mode.HELD));
        tossButton = button("Lancer", () -> select(Attempt.Mode.TOSS));
        modes.addView(heldButton, weight(0));
        modes.addView(tossButton, weight(8));

        guidance = label("", 15, MUTED, false);
        add(page, guidance, 10);

        LinearLayout panel = column();
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        panel.setPadding(dp(16), dp(12), dp(16), dp(16));
        panel.setBackground(surface(PANEL, BORDER, 24));
        add(page, panel, 16);

        status = label("", 13, LIME, true);
        status.setLetterSpacing(0.10f);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(panel, status, 1);
        dial = new Dial();
        panel.addView(dial, new LinearLayout.LayoutParams(dp(132), dp(107)));
        figure = label("", 27, INK, true);
        figure.setGravity(Gravity.CENTER);
        figure.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        panel.addView(figure);
        detail = label("", 14, MUTED, false);
        detail.setGravity(Gravity.CENTER);
        add(panel, detail, 5);

        LinearLayout metrics = new LinearLayout(this);
        add(panel, metrics, 14);
        turns = metric(metrics, "Tours complets", 0);
        multiplier = metric(metrics, "Multiplicateur", 8);

        primary = button("Calibrer et démarrer", this::primaryAction);
        add(page, primary, 16);
        cancel = button("Annuler l’essai", () -> interrupt(null));
        add(page, cancel, 6);
        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    private TextView metric(LinearLayout row, String caption, int margin) {
        LinearLayout cell = column();
        cell.setGravity(Gravity.CENTER);
        cell.setPadding(dp(4), dp(7), dp(4), dp(8));
        cell.setBackground(surface(BACK, BORDER, 14));
        row.addView(cell, weight(margin));
        TextView value = label("—", 26, INK, true);
        value.setGravity(Gravity.CENTER);
        TextView name = label(caption, 12, MUTED, false);
        name.setGravity(Gravity.CENTER);
        cell.addView(value);
        cell.addView(name);
        return value;
    }

    private void select(Attempt.Mode picked) {
        if (!active() && picked != mode) {
            mode = picked;
            attempt = null;
            notice = null;
            render();
        }
    }

    private void primaryAction() {
        if (active()) {
            attempt.stopHeld(SystemClock.elapsedRealtimeNanos());
            updatePhase();
            return;
        }
        if (mode == Attempt.Mode.TOSS && !tossAcknowledged) {
            new android.app.AlertDialog.Builder(this)
                    .setTitle("Mode Lancer expérimental")
                    .setMessage("En mode Tenu, le téléphone reste en main. Pour essayer le lancer, utilisez une surface souple et dégagez l’espace autour de vous.")
                    .setNegativeButton("Retour", null)
                    .setPositiveButton("Calibrer", (dialog, which) -> {
                        tossAcknowledged = true;
                        start();
                    })
                    .show();
        } else {
            start();
        }
    }

    private void start() {
        if (gyro == null || (mode == Attempt.Mode.TOSS && accel == null)) {
            return;
        }
        notice = null;
        attempt = new Attempt(mode, SystemClock.elapsedRealtimeNanos(), gyro.getMaximumRange());
        boolean available = sensors.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME);
        if (mode == Attempt.Mode.TOSS) {
            available &= sensors.registerListener(this, accel, SensorManager.SENSOR_DELAY_GAME);
        }
        if (!available) {
            interrupt("Impossible de démarrer la lecture des capteurs.");
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        updatePhase();
        handler.postDelayed(ticker, 100);
    }

    @Override public void onSensorChanged(SensorEvent event) {
        if (!active()) {
            return;
        }
        Motion.Sample sample = new Motion.Sample(event.timestamp, event.values[0], event.values[1], event.values[2]);
        if (event.sensor.getType() == Sensor.TYPE_GYROSCOPE) {
            attempt.gyroscope(sample);
        } else if (event.sensor.getType() == Sensor.TYPE_ACCELEROMETER) {
            attempt.accelerometer(sample);
        }
        updatePhase();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    @Override protected void onPause() {
        super.onPause();
        if (active()) {
            interrupt("Mesure interrompue lorsque l’application a quitté l’écran.");
        }
    }

    private void interrupt(String message) {
        stopSensors();
        attempt = null;
        notice = message;
        render();
    }

    private void stopSensors() {
        sensors.unregisterListener(this);
        handler.removeCallbacks(ticker);
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private boolean active() {
        return attempt != null && attempt.phase != Attempt.Phase.DONE;
    }

    private void updatePhase() {
        if (attempt.phase != shownPhase) {
            if (attempt.phase == Attempt.Phase.DONE) {
                stopSensors();
            }
            render();
        }
    }

    private void render() {
        shownPhase = attempt == null ? null : attempt.phase;
        boolean held = mode == Attempt.Mode.HELD;
        boolean measuring = active();
        boolean recording = shownPhase == Attempt.Phase.RECORDING;
        style(heldButton, held, !measuring && gyro != null);
        style(tossButton, !held, !measuring && gyro != null && accel != null);
        style(primary, true, gyro != null && (!measuring || (held && recording)));
        style(cancel, false, measuring);
        cancel.setVisibility(measuring ? View.VISIBLE : View.GONE);
        primary.setText(measuring ? (held && recording ? "Terminer la mesure" : "Mesure en cours") :
                (shownPhase == Attempt.Phase.DONE ? "Nouvel essai" : "Calibrer et démarrer"));
        guidance.setText(held ? (accel == null
                ? "Gardez le téléphone en main. Lancer indisponible sans accéléromètre."
                : "Gardez le téléphone en main et faites-le pivoter.") :
                "La mesure isole le vol jusqu’à la reprise d’appui.");
        showMetrics("—", "—");

        if (gyro == null) {
            display("CAPTEUR ABSENT", "Gyroscope indisponible", "Cet appareil ne peut pas mesurer les rotations.", WARNING, 0);
        } else if (shownPhase == null) {
            display(notice == null ? "PRÊT" : "MESURE INTERROMPUE", "À vous de tourner",
                    notice == null ? "Immobilisez le téléphone pour calibrer le départ." : notice,
                    notice == null ? LIME : WARNING, 0);
        } else {
            switch (shownPhase) {
                case CALIBRATING -> display("CALIBRATION", "Restez immobile", "Le gyroscope se règle automatiquement.", LIME, 0.25f);
                case ARMED -> display("LANCER ARMÉ", "En attente du vol", "Lancez dans les 10 secondes.", LIME, 0.48f);
                case RECORDING -> display(held ? "MODE TENU" : "VOL DÉTECTÉ", "Rotation en cours",
                        held ? "Arrêtez le mouvement pour terminer automatiquement." : "Mesure jusqu’à la réception.",
                        LIME, 0.73f);
                case DONE -> showResult();
            }
        }
    }

    private void showResult() {
        if (attempt.failure != null) {
            String explanation = switch (attempt.failure) {
                case CALIBRATION_TIMEOUT -> "L’immobilité du téléphone n’a pas pu être confirmée.";
                case NO_FLIGHT -> "Aucune phase de chute libre exploitable dans le délai.";
                case NO_LANDING -> "La fin du vol n’a pas pu être confirmée.";
            };
            display("ESSAI INTERROMPU", "Mesure indisponible", explanation, WARNING, 0.15f);
            return;
        }
        Motion.Result result = attempt.result;
        switch (result.verdict()) {
            case NO_ROTATION -> {
                showMetrics("0", "×0");
                display("TERMINÉ", "Aucune rotation", "Le mouvement mesuré est trop faible pour compter un tour.", LIME, 0);
            }
            case INCOMPLETE -> display("SIGNAL INCERTAIN", "Mesure incomplète",
                    "Fenêtre trop courte, données manquantes ou gyroscope saturé.", WARNING, 0.15f);
            case AMBIGUOUS -> display("SIGNAL INCERTAIN", "Figure indéterminée",
                    "Plusieurs axes sont engagés ou la rotation change de sens.", WARNING, 0.42f);
            case PARTIAL, FIGURE -> {
                String axis = switch (result.axis()) {
                    case 0 -> "X · travers du téléphone";
                    case 1 -> "Y · longueur du téléphone";
                    default -> "Z · perpendiculaire à l’écran";
                };
                String description = axis + "\n" + String.format(Locale.FRANCE, "%+.2f tour(s) mesuré(s)", result.turns());
                showMetrics(Integer.toString(result.fullTurns()), "×" + result.fullTurns());
                if (result.verdict() == Motion.Verdict.PARTIAL) {
                    display("TERMINÉ", "Rotation partielle", description, LIME, (float) Math.abs(result.turns()));
                } else {
                    String name = switch (result.axis()) {
                        case 0 -> "Salto possible";
                        case 1 -> "Kickflip possible";
                        default -> "Spin possible";
                    };
                    display("FIGURE ESTIMÉE", name, description, LIME, 1);
                }
            }
        }
    }

    private void showMetrics(String count, String factor) {
        turns.setText(count);
        turns.setContentDescription("Tours complets " + count);
        multiplier.setText(factor);
        multiplier.setContentDescription("Multiplicateur " + factor);
    }

    private void display(String state, String title, String info, int color, float arc) {
        status.setText(state);
        status.setTextColor(color);
        figure.setText(title);
        detail.setText(info);
        dial.color = color;
        dial.arc = arc;
        dial.invalidate();
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView label(String words, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(words);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        return view;
    }

    private Button button(String text, Runnable action) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setMinHeight(dp(48));
        button.setPadding(dp(8), dp(8), dp(8), dp(8));
        button.setOnClickListener(v -> action.run());
        button.setStateListAnimator(null);
        return button;
    }

    private void style(Button button, boolean selected, boolean enabled) {
        int fill = enabled && selected ? LIME : PANEL;
        button.setEnabled(enabled);
        button.setSelected(selected);
        button.setTextColor(enabled && selected ? BACK : MUTED);
        button.setAlpha(enabled ? 1f : 0.65f);
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(0x337FAD67),
                surface(fill, enabled && selected ? LIME : BORDER, 14), null));
    }

    private GradientDrawable surface(int fill, int edge, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), edge);
        return shape;
    }

    private LinearLayout.LayoutParams weight(int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginStart(dp(margin));
        return params;
    }

    private void add(LinearLayout target, View child, int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(margin);
        target.addView(child, params);
    }

    private int dp(int size) {
        return Math.round(size * getResources().getDisplayMetrics().density);
    }

    private final class Dial extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int color = LIME;
        private float arc;

        Dial() {
            super(MainActivity.this);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = dp(38);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(4));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(BORDER);
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135, 270, false, paint);
            paint.setColor(color);
            canvas.drawArc(cx - radius, cy - radius, cx + radius, cy + radius, 135, Math.max(12, arc * 270), false, paint);
            paint.setStrokeWidth(dp(2));
            for (int i = 0; i <= 6; i++) {
                double radians = Math.toRadians(135 + i * 45);
                float x = (float) Math.cos(radians);
                float y = (float) Math.sin(radians);
                canvas.drawLine(cx + x * dp(29), cy + y * dp(29), cx + x * dp(32), cy + y * dp(32), paint);
            }
            canvas.drawLine(cx - dp(9), cy, cx + dp(9), cy, paint);
            canvas.drawLine(cx, cy - dp(9), cx, cy + dp(9), paint);
        }
    }
}
