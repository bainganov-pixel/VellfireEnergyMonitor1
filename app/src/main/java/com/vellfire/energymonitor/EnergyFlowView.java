package com.vellfire.energymonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

public class EnergyFlowView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint subTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private HybridState hybridState = new HybridState();
    private float animPhase = 0f;
    private float wheelAngle = 0f;
    private long lastFrameTime = 0L;

    // Layout geometry
    private final RectF carBody = new RectF();
    private final RectF wheelFL = new RectF();
    private final RectF wheelFR = new RectF();
    private final RectF wheelRL = new RectF();
    private final RectF wheelRR = new RectF();

    private final RectF boxEngine = new RectF();
    private final RectF boxFrontMotor = new RectF();
    private final RectF boxBattery = new RectF();
    private final RectF boxRearMotor = new RectF();

    // Axles
    private float frontAxleX, rearAxleX;

    // Energy Flow Paths (OEM E-Four Topology)
    private final Path pathEngToFrontAxle = new Path();
    private final Path pathEngToBatt = new Path();
    private final Path pathBattToFrontMot = new Path();
    private final Path pathFrontMotToAxle = new Path();
    private final Path pathBattToRearMot = new Path();
    private final Path pathRearMotToAxle = new Path();
    private final Path pathFrontAxleSplitTop = new Path();
    private final Path pathFrontAxleSplitBot = new Path();
    private final Path pathRearAxleSplitTop = new Path();
    private final Path pathRearAxleSplitBot = new Path();

    private final PathMeasure pathMeasure = new PathMeasure();
    private final float[] pos = new float[2];
    private final float[] tan = new float[2];

    // OEM Colors
    private final int COLOR_CYAN = Color.parseColor("#00E5FF");
    private final int COLOR_AMBER = Color.parseColor("#FFA726");
    private final int COLOR_GREEN = Color.parseColor("#00E676");
    private final int COLOR_TRACK_IDLE = Color.parseColor("#132847");

    public EnergyFlowView(Context context) {
        super(context);
        init();
    }

    public EnergyFlowView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public EnergyFlowView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);

        subTextPaint.setColor(Color.parseColor("#9DB4D4"));
        subTextPaint.setTextAlign(Paint.Align.CENTER);

        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void updateState(HybridState state) {
        this.hybridState = state;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);

        // Car silhouette (Front = Left, Rear = Right)
        carBody.set(w * 0.06f, h * 0.14f, w * 0.94f, h * 0.86f);

        // 4 Realistic Wheels (Front Left/Right, Rear Left/Right)
        float wheelW = w * 0.11f;
        float wheelH = h * 0.16f;
        frontAxleX = w * 0.21f;
        rearAxleX = w * 0.79f;

        wheelFL.set(frontAxleX - wheelW / 2f, h * 0.05f, frontAxleX + wheelW / 2f, h * 0.05f + wheelH);
        wheelFR.set(frontAxleX - wheelW / 2f, h * 0.95f - wheelH, frontAxleX + wheelW / 2f, h * 0.95f);
        wheelRL.set(rearAxleX - wheelW / 2f, h * 0.05f, rearAxleX + wheelW / 2f, h * 0.05f + wheelH);
        wheelRR.set(rearAxleX - wheelW / 2f, h * 0.95f - wheelH, rearAxleX + wheelW / 2f, h * 0.95f);

        // Engine (Top Front-Center, right behind front axle)
        boxEngine.set(w * 0.29f, h * 0.14f, w * 0.43f, h * 0.40f);

        // Front Electric Motor (Bottom Front-Center)
        boxFrontMotor.set(w * 0.29f, h * 0.58f, w * 0.43f, h * 0.84f);

        // HV Battery (Dead Center)
        boxBattery.set(w * 0.46f, h * 0.26f, w * 0.58f, h * 0.74f);

        // Rear Electric Motor (E-Four, between Battery and Rear Axle)
        boxRearMotor.set(w * 0.62f, h * 0.37f, w * 0.74f, h * 0.63f);

        buildPaths();
    }

    private void buildPaths() {
        float midY = getHeight() * 0.50f;
        float flBottom = wheelFL.bottom;
        float frTop = wheelFR.top;
        float rlBottom = wheelRL.bottom;
        float rrTop = wheelRR.top;

        // Front Axle Split (to FL and FR wheels)
        pathFrontAxleSplitTop.reset();
        pathFrontAxleSplitTop.moveTo(frontAxleX, midY);
        pathFrontAxleSplitTop.lineTo(frontAxleX, flBottom);

        pathFrontAxleSplitBot.reset();
        pathFrontAxleSplitBot.moveTo(frontAxleX, midY);
        pathFrontAxleSplitBot.lineTo(frontAxleX, frTop);

        // Engine -> Front Axle Junction
        pathEngToFrontAxle.reset();
        pathEngToFrontAxle.moveTo(boxEngine.left, boxEngine.centerY());
        pathEngToFrontAxle.lineTo(frontAxleX, boxEngine.centerY());
        pathEngToFrontAxle.lineTo(frontAxleX, midY);

        // Engine -> Battery (Charging)
        pathEngToBatt.reset();
        pathEngToBatt.moveTo(boxEngine.right, boxEngine.centerY());
        pathEngToBatt.lineTo(boxBattery.centerX(), boxEngine.centerY());
        pathEngToBatt.lineTo(boxBattery.centerX(), boxBattery.top);

        // Battery <-> Front Motor
        pathBattToFrontMot.reset();
        pathBattToFrontMot.moveTo(boxBattery.centerX(), boxBattery.bottom);
        pathBattToFrontMot.lineTo(boxBattery.centerX(), boxFrontMotor.centerY());
        pathBattToFrontMot.lineTo(boxFrontMotor.right, boxFrontMotor.centerY());

        // Front Motor <-> Front Axle Junction
        pathFrontMotToAxle.reset();
        pathFrontMotToAxle.moveTo(boxFrontMotor.left, boxFrontMotor.centerY());
        pathFrontMotToAxle.lineTo(frontAxleX, boxFrontMotor.centerY());
        pathFrontMotToAxle.lineTo(frontAxleX, midY);

        // Battery <-> Rear Motor (E-Four)
        pathBattToRearMot.reset();
        pathBattToRearMot.moveTo(boxBattery.right, boxBattery.centerY());
        pathBattToRearMot.lineTo(boxRearMotor.left, boxRearMotor.centerY());

        // Rear Motor <-> Rear Axle Junction
        pathRearMotToAxle.reset();
        pathRearMotToAxle.moveTo(boxRearMotor.right, boxRearMotor.centerY());
        pathRearMotToAxle.lineTo(rearAxleX, midY);

        // Rear Axle Split (to RL and RR wheels)
        pathRearAxleSplitTop.reset();
        pathRearAxleSplitTop.moveTo(rearAxleX, midY);
        pathRearAxleSplitTop.lineTo(rearAxleX, rlBottom);

        pathRearAxleSplitBot.reset();
        pathRearAxleSplitBot.moveTo(rearAxleX, midY);
        pathRearAxleSplitBot.lineTo(rearAxleX, rrTop);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        long now = System.currentTimeMillis();
        float dt = (lastFrameTime == 0L) ? 0.016f : Math.min((now - lastFrameTime) / 1000f, 0.05f);
        lastFrameTime = now;

        float flowSpeed = 0.70f;
        if (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) flowSpeed = 1.25f;
        else if (hybridState.mode == HybridState.Mode.REGENERATION) flowSpeed = 1.0f;
        else if (hybridState.mode == HybridState.Mode.STOPPED) flowSpeed = 0.25f;

        animPhase = (animPhase + dt * flowSpeed) % 1.0f;

        boolean moving = (hybridState.speed > 0 || (hybridState.isDemoMode &&
                hybridState.mode != HybridState.Mode.STOPPED &&
                hybridState.mode != HybridState.Mode.CHARGING_IDLE));

        if (moving) {
            float spin = (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) ? 280f : 160f;
            wheelAngle = (wheelAngle + dt * spin) % 360f;
        }

        // 1. Background & Car Silhouette
        drawOemCarBody(canvas);

        // 2. Energy Flow Lines & Animated Chevrons
        drawAllEnergyFlows(canvas);

        // 3. Realistic 3D-style Alloy Wheels
        drawAlloyWheel(canvas, wheelFL, moving);
        drawAlloyWheel(canvas, wheelFR, moving);
        drawAlloyWheel(canvas, wheelRL, moving);
        drawAlloyWheel(canvas, wheelRR, moving);

        // 4. Realistic 3D-style Hybrid Components
        drawEngine3D(canvas);
        drawElectricMotor3D(canvas, boxFrontMotor, "Перед. мотор", true);
        drawBattery3D(canvas);
        drawElectricMotor3D(canvas, boxRearMotor, "Задний мотор", false);

        postInvalidateOnAnimation();
    }

    private void drawOemCarBody(Canvas canvas) {
        // Subtle OEM blue radial background inside the car outline
        paint.setStyle(Paint.Style.FILL);
        RadialGradient grad = new RadialGradient(
                getWidth() * 0.5f, getHeight() * 0.5f, getWidth() * 0.5f,
                Color.parseColor("#132F57"), Color.parseColor("#081324"),
                Shader.TileMode.CLAMP);
        paint.setShader(grad);
        canvas.drawRoundRect(carBody, 56f, 56f, paint);
        paint.setShader(null);

        // Outer metallic outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(Color.parseColor("#2A4C7D"));
        canvas.drawRoundRect(carBody, 56f, 56f, paint);

        // Windshield & Rear Window lines
        paint.setStrokeWidth(1.5f);
        paint.setColor(Color.parseColor("#1E3C66"));
        RectF ws = new RectF(carBody.left + carBody.width() * 0.20f, carBody.top + 14f,
                carBody.left + carBody.width() * 0.34f, carBody.bottom - 14f);
        canvas.drawRoundRect(ws, 24f, 24f, paint);

        // Side Mirrors
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#183258"));
        float mirX = carBody.left + carBody.width() * 0.24f;
        canvas.drawRoundRect(new RectF(mirX, carBody.top - 10f, mirX + 18f, carBody.top + 4f), 5f, 5f, paint);
        canvas.drawRoundRect(new RectF(mirX, carBody.bottom - 4f, mirX + 18f, carBody.bottom + 10f), 5f, 5f, paint);

        // Taillights glow on braking/regen
        boolean regen = (hybridState.mode == HybridState.Mode.REGENERATION);
        paint.setColor(regen ? Color.parseColor("#FF2E2E") : Color.parseColor("#5C1922"));
        float tlH = carBody.height() * 0.14f;
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.top + 22f, carBody.right + 2f, carBody.top + 22f + tlH), 3f, 3f, paint);
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.bottom - 22f - tlH, carBody.right + 2f, carBody.bottom - 22f), 3f, 3f, paint);
    }

    private void drawAllEnergyFlows(Canvas canvas) {
        HybridState.Mode m = hybridState.mode;

        boolean engActive = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean engCharge = (m == HybridState.Mode.CHARGING_IDLE || m == HybridState.Mode.ENGINE_DRIVE);
        boolean evAssist = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean regen = (m == HybridState.Mode.REGENERATION);

        // 1. Engine -> Front Axle
        drawFlowPath(canvas, pathEngToFrontAxle, engActive ? COLOR_AMBER : COLOR_TRACK_IDLE, engActive, false);

        // 2. Engine -> Battery
        drawFlowPath(canvas, pathEngToBatt, engCharge ? COLOR_AMBER : COLOR_TRACK_IDLE, engCharge, false);

        // 3. Battery <-> Front Motor
        if (evAssist) {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_CYAN, true, false);
        } else if (regen) {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_GREEN, true, true);
        } else {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_TRACK_IDLE, false, false);
        }

        // 4. Front Motor <-> Front Axle
        if (evAssist) {
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_CYAN, true, false);
        } else if (regen) {
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_GREEN, true, true);
        } else {
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_TRACK_IDLE, false, false);
        }

        // 5. Front Axle Split (to FL & FR Wheels)
        int frontAxleColor = regen ? COLOR_GREEN : (engActive ? COLOR_AMBER : (evAssist ? COLOR_CYAN : COLOR_TRACK_IDLE));
        boolean frontAxleActive = (engActive || evAssist || regen);
        drawFlowPath(canvas, pathFrontAxleSplitTop, frontAxleColor, frontAxleActive, regen);
        drawFlowPath(canvas, pathFrontAxleSplitBot, frontAxleColor, frontAxleActive, regen);

        // 6. Battery <-> Rear Motor (E-Four 4WD)
        if (evAssist) {
            drawFlowPath(canvas, pathBattToRearMot, COLOR_CYAN, true, false);
            drawFlowPath(canvas, pathRearMotToAxle, COLOR_CYAN, true, false);
            drawFlowPath(canvas, pathRearAxleSplitTop, COLOR_CYAN, true, false);
            drawFlowPath(canvas, pathRearAxleSplitBot, COLOR_CYAN, true, false);
        } else if (regen) {
            drawFlowPath(canvas, pathBattToRearMot, COLOR_GREEN, true, true);
            drawFlowPath(canvas, pathRearMotToAxle, COLOR_GREEN, true, true);
            drawFlowPath(canvas, pathRearAxleSplitTop, COLOR_GREEN, true, true);
            drawFlowPath(canvas, pathRearAxleSplitBot, COLOR_GREEN, true, true);
        } else {
            drawFlowPath(canvas, pathBattToRearMot, COLOR_TRACK_IDLE, false, false);
            drawFlowPath(canvas, pathRearMotToAxle, COLOR_TRACK_IDLE, false, false);
            drawFlowPath(canvas, pathRearAxleSplitTop, COLOR_TRACK_IDLE, false, false);
            drawFlowPath(canvas, pathRearAxleSplitBot, COLOR_TRACK_IDLE, false, false);
        }
    }

    private void drawFlowPath(Canvas canvas, Path path, int color, boolean active, boolean reverse) {
        // Base track
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(active ? 8f : 5f);
        paint.setColor(color);
        paint.setAlpha(active ? 80 : 255);
        canvas.drawPath(path, paint);
        paint.setAlpha(255);

        if (!active) return;

        // Soft glow
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeWidth(18f);
        glowPaint.setColor(color);
        glowPaint.setAlpha(45);
        canvas.drawPath(path, glowPaint);

        // Animated OEM Chevrons
        pathMeasure.setPath(path, false);
        float len = pathMeasure.getLength();
        if (len <= 0) return;

        int count = Math.max(2, (int) (len / 42f));
        float size = 8.5f;

        for (int i = 0; i < count; i++) {
            float frac = (animPhase + (float) i / count) % 1.0f;
            if (reverse) frac = 1.0f - frac;

            if (pathMeasure.getPosTan(frac * len, pos, tan)) {
                float deg = (float) Math.toDegrees(Math.atan2(tan[1], tan[0]));
                if (reverse) deg += 180f;

                canvas.save();
                canvas.translate(pos[0], pos[1]);
                canvas.rotate(deg);

                chevronPaint.setStrokeWidth(5f);
                chevronPaint.setColor(color);
                chevronPaint.setAlpha(180);
                drawChevron(canvas, size);

                chevronPaint.setStrokeWidth(2.6f);
                chevronPaint.setColor(Color.WHITE);
                chevronPaint.setAlpha(255);
                drawChevron(canvas, size);

                canvas.restore();
            }
        }
    }

    private void drawChevron(Canvas canvas, float size) {
        Path p = new Path();
        p.moveTo(-size * 0.5f, -size * 0.7f);
        p.lineTo(size * 0.5f, 0f);
        p.lineTo(-size * 0.5f, size * 0.7f);
        canvas.drawPath(p, chevronPaint);
    }

    private void drawAlloyWheel(Canvas canvas, RectF rect, boolean moving) {
        // Tire outer rubber
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                Color.parseColor("#28303D"), Color.parseColor("#0B0E14"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 12f, 12f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2f);
        paint.setColor(Color.parseColor("#475873"));
        canvas.drawRoundRect(rect, 12f, 12f, paint);

        // Moving tire treads
        if (moving) {
            paint.setColor(Color.parseColor("#6B82A6"));
            paint.setStrokeWidth(2f);
            for (int i = 0; i < 4; i++) {
                float f = ((1.0f - animPhase) + i / 4.0f) % 1.0f;
                float tx = rect.left + 8f + f * (rect.width() - 16f);
                canvas.drawLine(tx, rect.top + 3f, tx, rect.bottom - 3f, paint);
            }
        }

        // Alloy Rim center emblem (silver metallic circle with spinning spokes)
        float r = Math.min(rect.width(), rect.height()) * 0.34f;
        float cx = rect.centerX();
        float cy = rect.centerY();

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#A8B8D0"));
        canvas.drawCircle(cx, cy, r, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setColor(Color.parseColor("#243145"));

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(wheelAngle);
        for (int i = 0; i < 5; i++) {
            canvas.drawLine(0, 0, r * 0.9f, 0, paint);
            canvas.rotate(72f);
        }
        canvas.restore();
    }

    private void drawEngine3D(Canvas canvas) {
        boolean active = (hybridState.mode == HybridState.Mode.ENGINE_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);

        float l = boxEngine.left, t = boxEngine.top, r = boxEngine.right, b = boxEngine.bottom;
        float w = boxEngine.width(), h = boxEngine.height();

        // Metallic block shadow/body
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(l, t, r, b,
                Color.parseColor("#D5DFED"), Color.parseColor("#5B6E87"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(l + w * 0.08f, t + h * 0.12f, r - w * 0.08f, b - h * 0.12f), 10f, 10f, paint);
        paint.setShader(null);

        // Valve cover ribs (V6/I4 look)
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(active ? COLOR_AMBER : Color.parseColor("#2F3E54"));
        canvas.drawRoundRect(new RectF(l + w * 0.08f, t + h * 0.12f, r - w * 0.08f, b - h * 0.12f), 10f, 10f, paint);

        paint.setColor(Color.parseColor("#263447"));
        for (int i = 1; i <= 3; i++) {
            float ry = t + h * (0.22f + i * 0.13f);
            canvas.drawLine(l + w * 0.18f, ry, r - w * 0.18f, ry, paint);
        }

        // Label below engine
        textPaint.setTextSize(h * 0.17f);
        textPaint.setColor(active ? COLOR_AMBER : Color.WHITE);
        String label = active && hybridState.rpm > 0 ? "ДВС " + hybridState.rpm : "ДВС 2.4L";
        canvas.drawText(label, boxEngine.centerX(), b + h * 0.14f, textPaint);
    }

    private void drawElectricMotor3D(Canvas canvas, RectF rect, String label, boolean isFront) {
        boolean active = (hybridState.mode != HybridState.Mode.STOPPED);
        if (isFront && hybridState.mode == HybridState.Mode.ENGINE_DRIVE) active = false;
        if (!isFront && hybridState.mode == HybridState.Mode.CHARGING_IDLE) active = false;

        int accent = (hybridState.mode == HybridState.Mode.REGENERATION) ? COLOR_GREEN :
                (active ? COLOR_CYAN : Color.parseColor("#475C7A"));

        float l = rect.left + rect.width() * 0.12f;
        float r = rect.right - rect.width() * 0.12f;
        float t = rect.top + rect.height() * 0.15f;
        float b = rect.bottom - rect.height() * 0.15f;

        // Cylindrical metallic housing
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(l, t, l, b,
                Color.parseColor("#DCE6F5"), Color.parseColor("#4D5F78"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(new RectF(l, t, r, b), 12f, 12f, paint);
        paint.setShader(null);

        // Cooling fins (vertical stripes)
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.5f);
        paint.setColor(Color.parseColor("#2E3D52"));
        int fins = 5;
        for (int i = 1; i < fins; i++) {
            float fx = l + (r - l) * ((float) i / fins);
            canvas.drawLine(fx, t + 4f, fx, b - 4f, paint);
        }

        // Glowing accent ring
        paint.setStrokeWidth(2.4f);
        paint.setColor(accent);
        canvas.drawRoundRect(new RectF(l, t, r, b), 12f, 12f, paint);

        // Label
        textPaint.setTextSize(rect.height() * 0.15f);
        textPaint.setColor(active ? accent : Color.WHITE);
        canvas.drawText(label, rect.centerX(), b + rect.height() * 0.18f, textPaint);
    }

    private void drawBattery3D(Canvas canvas) {
        boolean charging = (hybridState.current < -0.5);
        int border = charging ? COLOR_GREEN : COLOR_CYAN;

        // Metallic Battery Casing
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(boxBattery.left, boxBattery.top, boxBattery.right, boxBattery.bottom,
                Color.parseColor("#1B2B45"), Color.parseColor("#0D1729"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(boxBattery, 10f, 10f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(border);
        canvas.drawRoundRect(boxBattery, 10f, 10f, paint);

        // Top Terminals / Cooling Cap
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#8CA1BF"));
        float capW = boxBattery.width() * 0.22f;
        canvas.drawRect(boxBattery.left + boxBattery.width() * 0.18f, boxBattery.top - 6f,
                boxBattery.left + boxBattery.width() * 0.18f + capW, boxBattery.top, paint);
        canvas.drawRect(boxBattery.right - boxBattery.width() * 0.18f - capW, boxBattery.top - 6f,
                boxBattery.right - boxBattery.width() * 0.18f, boxBattery.top, paint);

        // Vertical Segmented Bars (bottom to top, like real Toyota monitor)
        int totalBars = 8;
        int filledBars = Math.max(1, Math.round((float) (hybridState.soc / 100.0) * totalBars));

        float pad = boxBattery.width() * 0.12f;
        float barAreaTop = boxBattery.top + boxBattery.height() * 0.22f;
        float barAreaBot = boxBattery.bottom - boxBattery.height() * 0.08f;
        float barGap = 4f;
        float barH = (barAreaBot - barAreaTop - (totalBars - 1) * barGap) / totalBars;

        for (int i = 0; i < totalBars; i++) {
            int barIdxFromBottom = totalBars - 1 - i;
            float by = barAreaTop + i * (barH + barGap);
            RectF br = new RectF(boxBattery.left + pad, by, boxBattery.right - pad, by + barH);

            if (barIdxFromBottom < filledBars) {
                paint.setColor((barIdxFromBottom < 2) ? Color.parseColor("#FF5252") :
                        (charging ? COLOR_GREEN : COLOR_CYAN));
                if (charging) {
                    float wave = (float) Math.sin((animPhase * Math.PI * 2) - barIdxFromBottom * 0.7);
                    paint.setAlpha((int) (185 + 70 * wave));
                }
            } else {
                paint.setColor(Color.parseColor("#16233B"));
                paint.setAlpha(255);
            }
            canvas.drawRoundRect(br, 3f, 3f, paint);
        }
        paint.setAlpha(255);

        // SOC % Header inside top of battery
        textPaint.setTextSize(boxBattery.height() * 0.12f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.format("ВВБ %.0f%%", hybridState.soc), boxBattery.centerX(),
                boxBattery.top + boxBattery.height() * 0.15f, textPaint);
    }
            }
