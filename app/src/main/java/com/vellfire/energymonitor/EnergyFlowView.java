package com.vellfire.energymonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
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

/**
 * Cohesive 3D-Perspective Toyota OEM Energy Monitor View.
 * Features unified camera perspective, drop shadows, spinning 3D 5-spoke wheels,
 * vibrating & pulley-spinning ICE engine, spinning electric motor rotor,
 * and live animated HV battery pack.
 */
public class EnergyFlowView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint arrowHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private HybridState hybridState = new HybridState();
    private float animPhase = 0f;
    private float wheelAngle = 0f;
    private float pulleyAngle = 0f;
    private float motorAngle = 0f;
    private float timeSec = 0f;
    private long lastFrameTime = 0L;

    // Unified Layout Geometry (matching classic Toyota OEM Energy Monitor)
    private final RectF carBody = new RectF();
    private final RectF wheelFL = new RectF();
    private final RectF wheelFR = new RectF();
    private final RectF wheelRL = new RectF();
    private final RectF wheelRR = new RectF();

    private final RectF boxEngine = new RectF();
    private final RectF boxMotor = new RectF();
    private final RectF boxBattery = new RectF();

    private float frontAxleX, rearAxleX;

    // Parallel OEM Highways:
    private final Path pathEngToFrontSplitTop = new Path();
    private final Path pathEngToFrontSplitBot = new Path();
    private final Path pathEngToMotor = new Path();
    private final Path pathEngToRearSplitTop = new Path();
    private final Path pathEngToRearSplitBot = new Path();

    private final Path pathBattToMotor = new Path();
    private final Path pathMotorToFrontTop = new Path();
    private final Path pathMotorToFrontBot = new Path();
    private final Path pathMotorToRearTop = new Path();
    private final Path pathMotorToRearBot = new Path();

    private final PathMeasure pathMeasure = new PathMeasure();
    private final float[] pos = new float[2];
    private final float[] tan = new float[2];

    // Classic Toyota OEM Colors
    private final int COLOR_ORANGE_ICE = Color.parseColor("#FF6D1F");
    private final int COLOR_YELLOW_EV = Color.parseColor("#FFD600");
    private final int COLOR_GREEN_REGEN = Color.parseColor("#00E676");
    private final int COLOR_CYAN_BATT = Color.parseColor("#00E5FF");
    private final int COLOR_TRACK_IDLE = Color.parseColor("#13305C");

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
        textPaint.setShadowLayer(4f, 0f, 2f, Color.BLACK);

        arrowHeadPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        arrowHeadPaint.setStrokeJoin(Paint.Join.ROUND);

        shadowPaint.setStyle(Paint.Style.FILL);
        shadowPaint.setColor(Color.parseColor("#66000000"));
    }

    public void updateState(HybridState state) {
        this.hybridState = state;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);

        // Blue OEM Car Body Silhouette
        carBody.set(w * 0.04f, h * 0.14f, w * 0.96f, h * 0.86f);

        // 4 Wheels in unified 3D perspective
        float wheelW = w * 0.12f;
        float wheelH = h * 0.21f;
        frontAxleX = w * 0.27f;
        rearAxleX = w * 0.77f;

        wheelFL.set(frontAxleX - wheelW / 2f, h * 0.03f, frontAxleX + wheelW / 2f, h * 0.03f + wheelH);
        wheelFR.set(frontAxleX - wheelW / 2f, h * 0.97f - wheelH, frontAxleX + wheelW / 2f, h * 0.97f);
        wheelRL.set(rearAxleX - wheelW / 2f, h * 0.03f, rearAxleX + wheelW / 2f, h * 0.03f + wheelH);
        wheelRR.set(rearAxleX - wheelW / 2f, h * 0.97f - wheelH, rearAxleX + wheelW / 2f, h * 0.97f);

        // 1. Engine (Far Left, in front of front axle)
        boxEngine.set(w * 0.03f, h * 0.27f, w * 0.18f, h * 0.63f);

        // 2. Electric Motor (Bottom Center)
        boxMotor.set(w * 0.35f, h * 0.56f, w * 0.51f, h * 0.87f);

        // 3. HV Battery (Top Right-Center)
        boxBattery.set(w * 0.55f, h * 0.06f, w * 0.68f, h * 0.49f);

        buildOemPaths(h);
    }

    private void buildOemPaths(int h) {
        float engOutX = boxEngine.right - 4f;
        float orangeY = h * 0.40f;   // Upper parallel highway (Engine)
        float yellowY = h * 0.49f;   // Lower parallel highway (Electric Motor)

        float flBottom = wheelFL.bottom - 6f;
        float frTop = wheelFR.top + 6f;
        float rlBottom = wheelRL.bottom - 6f;
        float rrTop = wheelRR.top + 6f;

        float frontOrangeX = frontAxleX - 10f;
        float frontYellowX = frontAxleX + 10f;
        float rearOrangeX = rearAxleX + 10f;
        float rearYellowX = rearAxleX - 10f;

        // --- ORANGE ENGINE HIGHWAYS ---
        pathEngToFrontSplitTop.reset();
        pathEngToFrontSplitTop.moveTo(engOutX, orangeY);
        pathEngToFrontSplitTop.lineTo(frontOrangeX, orangeY);
        pathEngToFrontSplitTop.lineTo(frontOrangeX, flBottom);

        pathEngToFrontSplitBot.reset();
        pathEngToFrontSplitBot.moveTo(engOutX, orangeY);
        pathEngToFrontSplitBot.lineTo(frontOrangeX, orangeY);
        pathEngToFrontSplitBot.lineTo(frontOrangeX, frTop);

        pathEngToMotor.reset();
        pathEngToMotor.moveTo(engOutX, orangeY + 14f);
        pathEngToMotor.lineTo(boxMotor.left - 10f, orangeY + 14f);
        pathEngToMotor.lineTo(boxMotor.left - 10f, boxMotor.centerY());
        pathEngToMotor.lineTo(boxMotor.left + 4f, boxMotor.centerY());

        pathEngToRearSplitTop.reset();
        pathEngToRearSplitTop.moveTo(engOutX, orangeY);
        pathEngToRearSplitTop.lineTo(rearOrangeX, orangeY);
        pathEngToRearSplitTop.lineTo(rearOrangeX, rlBottom);

        pathEngToRearSplitBot.reset();
        pathEngToRearSplitBot.moveTo(engOutX, orangeY);
        pathEngToRearSplitBot.lineTo(rearOrangeX, orangeY);
        pathEngToRearSplitBot.lineTo(rearOrangeX, rrTop);

        // --- YELLOW/GREEN ELECTRIC HIGHWAYS ---
        float battLeft = boxBattery.left + 6f;
        float battBotY = boxBattery.bottom - 14f;
        float motTopY = boxMotor.top + 6f;
        float motInX = boxMotor.centerX() + 18f;
        float motOutX = boxMotor.centerX() - 18f;

        pathBattToMotor.reset();
        pathBattToMotor.moveTo(battLeft, battBotY);
        pathBattToMotor.lineTo(motInX, battBotY);
        pathBattToMotor.lineTo(motInX, motTopY);

        pathMotorToFrontTop.reset();
        pathMotorToFrontTop.moveTo(motOutX, motTopY);
        pathMotorToFrontTop.lineTo(motOutX, yellowY);
        pathMotorToFrontTop.lineTo(frontYellowX, yellowY);
        pathMotorToFrontTop.lineTo(frontYellowX, flBottom);

        pathMotorToFrontBot.reset();
        pathMotorToFrontBot.moveTo(motOutX, motTopY);
        pathMotorToFrontBot.lineTo(motOutX, yellowY);
        pathMotorToFrontBot.lineTo(frontYellowX, yellowY);
        pathMotorToFrontBot.lineTo(frontYellowX, frTop);

        pathMotorToRearTop.reset();
        pathMotorToRearTop.moveTo(motOutX, motTopY);
        pathMotorToRearTop.lineTo(motOutX, yellowY);
        pathMotorToRearTop.lineTo(rearYellowX, yellowY);
        pathMotorToRearTop.lineTo(rearYellowX, rlBottom);

        pathMotorToRearBot.reset();
        pathMotorToRearBot.moveTo(motOutX, motTopY);
        pathMotorToRearBot.lineTo(motOutX, yellowY);
        pathMotorToRearBot.lineTo(rearYellowX, yellowY);
        pathMotorToRearBot.lineTo(rearYellowX, rrTop);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        long now = System.currentTimeMillis();
        float dt = (lastFrameTime == 0L) ? 0.016f : Math.min((now - lastFrameTime) / 1000f, 0.05f);
        lastFrameTime = now;
        timeSec += dt;

        float flowSpeed = 0.75f;
        if (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) flowSpeed = 1.25f;
        else if (hybridState.mode == HybridState.Mode.REGENERATION) flowSpeed = 1.05f;
        else if (hybridState.mode == HybridState.Mode.STOPPED) flowSpeed = 0.25f;

        animPhase = (animPhase + dt * flowSpeed) % 1.0f;

        boolean moving = (hybridState.speed > 0 || (hybridState.isDemoMode &&
                hybridState.mode != HybridState.Mode.STOPPED &&
                hybridState.mode != HybridState.Mode.CHARGING_IDLE));

        if (moving) {
            float spd = hybridState.speed > 0 ? hybridState.speed : 45f;
            float wheelRate = (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) ? 380f : (spd * 5.5f);
            wheelAngle = (wheelAngle + dt * wheelRate) % 360f;
        }

        boolean engActive = (hybridState.mode == HybridState.Mode.ENGINE_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);
        if (engActive) {
            float rpmRate = hybridState.rpm > 0 ? (hybridState.rpm * 0.28f) : 420f;
            pulleyAngle = (pulleyAngle + dt * rpmRate) % 360f;
        }

        boolean motActive = (hybridState.mode != HybridState.Mode.STOPPED);
        if (motActive) {
            float mRate = (hybridState.mode == HybridState.Mode.REGENERATION) ? -320f : 360f;
            motorAngle = (motorAngle + dt * mRate) % 360f;
        }

        // 1. Blue OEM Car Chassis
        drawOemCarBody(canvas);

        // 2. Parallel Segmented OEM Energy Highways
        drawAllOemHighways(canvas);

        // 3. Draw 4 Spinning 3D-Perspective Alloy Wheels
        int wheelGlow = moving ? getActiveFlowColor() : 0;
        drawWheel3D(canvas, wheelFL, moving, wheelGlow);
        drawWheel3D(canvas, wheelFR, moving, wheelGlow);
        drawWheel3D(canvas, wheelRL, moving, wheelGlow);
        drawWheel3D(canvas, wheelRR, moving, wheelGlow);

        // 4. Draw Vibrating & Spinning 3D Engine (Far Left)
        drawEngine3D(canvas, engActive);

        // 5. Draw Spinning 3D Electric Motor (Bottom Center)
        drawMotor3D(canvas, motActive);

        // 6. Draw Alive Working 3D HV Battery (Top Right-Center)
        drawBattery3D(canvas);

        postInvalidateOnAnimation();
    }

    private int getActiveFlowColor() {
        if (hybridState.mode == HybridState.Mode.REGENERATION) return COLOR_GREEN_REGEN;
        if (hybridState.mode == HybridState.Mode.ENGINE_DRIVE || hybridState.mode == HybridState.Mode.HYBRID_ASSIST) return COLOR_ORANGE_ICE;
        return COLOR_YELLOW_EV;
    }

    private void drawWheel3D(Canvas canvas, RectF rect, boolean moving, int glowColor) {
        // Floor shadow under tire
        RectF sh = new RectF(rect.left + 4f, rect.top + 6f, rect.right + 4f, rect.bottom + 8f);
        canvas.drawRoundRect(sh, 18f, 18f, shadowPaint);

        if (glowColor != 0) {
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(6f);
            glowPaint.setColor(glowColor);
            glowPaint.setAlpha(90);
            canvas.drawRoundRect(rect, 18f, 18f, glowPaint);
        }

        // 3D Tire cylindrical body (dark rubber gradient)
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(rect.left, rect.top, rect.left, rect.bottom,
                Color.parseColor("#384252"), Color.parseColor("#0B0E14"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(rect, 18f, 18f, paint);
        paint.setShader(null);

        // Moving horizontal tire treads across top/bottom rubber edge
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(Color.parseColor("#546278"));
        float treadOffset = moving ? (wheelAngle / 360f) * 18f : 0f;
        for (float tx = rect.left + 10f + (treadOffset % 14f); tx < rect.right - 10f; tx += 14f) {
            canvas.drawLine(tx, rect.top + 2f, tx + 3f, rect.top + 8f, paint);
            canvas.drawLine(tx, rect.bottom - 8f, tx + 3f, rect.bottom - 2f, paint);
        }

        // 3D Foreshortened Alloy Rim (Elliptical 3D Perspective!)
        float cx = rect.centerX();
        float cy = rect.centerY();
        float rimR = Math.min(rect.width(), rect.height()) * 0.42f;

        canvas.save();
        canvas.translate(cx, cy);
        canvas.scale(1.0f, 0.72f); // 3D perspective tilt matching Toyota OEM view!

        // Inner dark brake disc
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#1D2430"));
        canvas.drawCircle(0, 0, rimR, paint);

        // Brake caliper accent
        paint.setColor(Color.parseColor("#B83B2E"));
        canvas.drawArc(new RectF(-rimR * 0.72f, -rimR * 0.72f, rimR * 0.72f, rimR * 0.72f),
                -30f, 55f, true, paint);

        // Metallic outer rim lip
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4.5f);
        paint.setShader(new LinearGradient(-rimR, -rimR, rimR, rimR,
                Color.parseColor("#F0F4FA"), Color.parseColor("#6A7B94"), Shader.TileMode.CLAMP));
        canvas.drawCircle(0, 0, rimR, paint);
        paint.setShader(null);

        // Spinning 5-Spoke Alloy Rim!
        canvas.rotate(wheelAngle);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(-rimR, -rimR, rimR, rimR,
                Color.parseColor("#E3EAF5"), Color.parseColor("#7A8CA8"), Shader.TileMode.CLAMP));

        for (int i = 0; i < 5; i++) {
            Path spoke = new Path();
            spoke.moveTo(-rimR * 0.14f, 0);
            spoke.lineTo(-rimR * 0.19f, -rimR * 0.92f);
            spoke.lineTo(rimR * 0.19f, -rimR * 0.92f);
            spoke.lineTo(rimR * 0.14f, 0);
            spoke.close();
            canvas.drawPath(spoke, paint);
            canvas.rotate(72f);
        }
        paint.setShader(null);

        // Center hubcap
        paint.setColor(Color.parseColor("#C7D4E8"));
        canvas.drawCircle(0, 0, rimR * 0.28f, paint);
        paint.setColor(Color.parseColor("#2A3547"));
        canvas.drawCircle(0, 0, rimR * 0.13f, paint);

        canvas.restore();
    }

    private void drawEngine3D(Canvas canvas, boolean active) {
        // Engine hum/vibration when running!
        float shakeX = active ? (float) Math.sin(timeSec * 58f) * 1.4f : 0f;
        float shakeY = active ? (float) Math.cos(timeSec * 65f) * 1.2f : 0f;

        canvas.save();
        canvas.translate(shakeX, shakeY);

        RectF r = boxEngine;
        float w = r.width();
        float h = r.height();

        // Floor shadow
        canvas.drawRoundRect(new RectF(r.left + 6f, r.top + 8f, r.right + 4f, r.bottom + 8f), 14f, 14f, shadowPaint);

        // Warm amber glow when running
        if (active) {
            float pulse = 0.7f + 0.3f * (float) Math.sin(timeSec * 8f);
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setShader(new RadialGradient(r.centerX(), r.centerY(), Math.max(w, h) * 0.7f,
                    Color.argb((int) (95 * pulse), 255, 109, 31), Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(r.centerX(), r.centerY(), Math.max(w, h) * 0.7f, glowPaint);
            glowPaint.setShader(null);
        }

        // Main 3D Metallic Engine Block
        RectF block = new RectF(r.left + w * 0.08f, r.top + h * 0.08f, r.right - w * 0.08f, r.bottom - h * 0.14f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(block.left, block.top, block.right, block.bottom,
                Color.parseColor("#E8EFFA"), Color.parseColor("#54667D"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(block, 12f, 12f, paint);
        paint.setShader(null);

        // Top Valve Cover (3D beveled)
        RectF valve = new RectF(block.left + block.width() * 0.08f, block.top + block.height() * 0.08f,
                block.right - block.width() * 0.08f, block.top + block.height() * 0.45f);
        paint.setShader(new LinearGradient(valve.left, valve.top, valve.left, valve.bottom,
                Color.parseColor("#FFFFFF"), Color.parseColor("#8A9CB5"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(valve, 8f, 8f, paint);
        paint.setShader(null);

        // Intake Manifold Pipes (4 cylinders)
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(4.5f);
        paint.setColor(Color.parseColor("#3B4B61"));
        for (int i = 0; i < 4; i++) {
            float px = valve.left + valve.width() * (0.18f + i * 0.21f);
            canvas.drawLine(px, valve.bottom + 2f, px, block.bottom - 8f, paint);
        }

        // Two Spinning Pulleys + Animated Belt!
        float p1x = block.left + block.width() * 0.30f;
        float p1y = block.bottom - 4f;
        float p1r = block.width() * 0.17f;

        float p2x = block.left + block.width() * 0.72f;
        float p2y = block.bottom - 8f;
        float p2r = block.width() * 0.13f;

        // Animated Serpentine Belt
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3.5f);
        paint.setColor(Color.parseColor("#1D2430"));
        canvas.drawLine(p1x, p1y - p1r, p2x, p2y - p2r, paint);
        canvas.drawLine(p1x, p1y + p1r, p2x, p2y + p2r, paint);

        drawSpinningPulley(canvas, p1x, p1y, p1r, active ? COLOR_ORANGE_ICE : Color.parseColor("#7D8FA8"));
        drawSpinningPulley(canvas, p2x, p2y, p2r, active ? COLOR_ORANGE_ICE : Color.parseColor("#7D8FA8"));

        // Border highlight
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(active ? COLOR_ORANGE_ICE : Color.parseColor("#4E627D"));
        canvas.drawRoundRect(block, 12f, 12f, paint);

        canvas.restore();

        // Label below engine
        textPaint.setTextSize(h * 0.14f);
        textPaint.setColor(active ? COLOR_ORANGE_ICE : Color.WHITE);
        String engLabel = active && hybridState.rpm > 0 ? "ДВС " + hybridState.rpm : "ДВС";
        canvas.drawText(engLabel, r.centerX(), r.bottom + h * 0.10f, textPaint);
    }

    private void drawSpinningPulley(Canvas canvas, float cx, float cy, float r, int rimColor) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#2B3647"));
        canvas.drawCircle(cx, cy, r, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(rimColor);
        canvas.drawCircle(cx, cy, r, paint);

        canvas.save();
        canvas.translate(cx, cy);
        canvas.rotate(pulleyAngle);
        paint.setColor(Color.parseColor("#D4DFED"));
        paint.setStrokeWidth(2f);
        for (int i = 0; i < 3; i++) {
            canvas.drawLine(0, 0, r * 0.85f, 0, paint);
            canvas.rotate(120f);
        }
        canvas.restore();
    }

    private void drawMotor3D(Canvas canvas, boolean active) {
        RectF r = boxMotor;
        float w = r.width();
        float h = r.height();

        int accent = (hybridState.mode == HybridState.Mode.REGENERATION) ? COLOR_GREEN_REGEN :
                (active ? COLOR_YELLOW_EV : Color.parseColor("#4D6380"));

        // Floor shadow
        canvas.drawRoundRect(new RectF(r.left + 8f, r.top + 8f, r.right + 4f, r.bottom - 2f), 14f, 14f, shadowPaint);

        if (active) {
            float pulse = 0.65f + 0.35f * (float) Math.sin(timeSec * 7f);
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setShader(new RadialGradient(r.centerX(), r.centerY(), Math.max(w, h) * 0.65f,
                    Color.argb((int) (85 * pulse), Color.red(accent), Color.green(accent), Color.blue(accent)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(r.centerX(), r.centerY(), Math.max(w, h) * 0.65f, glowPaint);
            glowPaint.setShader(null);
        }

        // Ribbed Metallic Cylinder Body
        RectF body = new RectF(r.left + w * 0.08f, r.top + h * 0.14f, r.right - w * 0.08f, r.bottom - h * 0.14f);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(body.left, body.top, body.left, body.bottom,
                Color.parseColor("#E3ECF7"), Color.parseColor("#4A5C75"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(body, 14f, 14f, paint);
        paint.setShader(null);

        // Vertical cooling fins
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.8f);
        paint.setColor(Color.parseColor("#2F3E52"));
        for (int i = 1; i <= 5; i++) {
            float fx = body.left + body.width() * (0.28f + i * 0.11f);
            canvas.drawLine(fx, body.top + 3f, fx, body.bottom - 3f, paint);
        }

        // Front Rotor End-Bell (Spinning Copper/Neon Commutator!)
        float rx = body.left + body.height() * 0.45f;
        float ry = body.centerY();
        float rr = body.height() * 0.38f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#182233"));
        canvas.drawCircle(rx, ry, rr, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(accent);
        canvas.drawCircle(rx, ry, rr, paint);

        // Spinning Rotor Blades inside Motor!
        canvas.save();
        canvas.translate(rx, ry);
        canvas.rotate(motorAngle);
        paint.setStrokeWidth(2.2f);
        paint.setColor(active ? accent : Color.parseColor("#5B708C"));
        for (int i = 0; i < 4; i++) {
            canvas.drawLine(0, 0, rr * 0.80f, 0, paint);
            canvas.rotate(90f);
        }
        canvas.restore();

        // Outer highlight stroke
        paint.setStrokeWidth(2.2f);
        paint.setColor(accent);
        canvas.drawRoundRect(body, 14f, 14f, paint);

        // Label
        textPaint.setTextSize(h * 0.13f);
        textPaint.setColor(active ? accent : Color.WHITE);
        canvas.drawText("Электромотор", r.centerX(), r.bottom + h * 0.08f, textPaint);
    }

    private void drawBattery3D(Canvas canvas) {
        RectF r = boxBattery;
        boolean charging = (hybridState.current < -0.5);
        boolean discharging = (hybridState.current > 0.5);
        int border = charging ? COLOR_GREEN_REGEN : COLOR_CYAN_BATT;

        // Floor shadow
        canvas.drawRoundRect(new RectF(r.left + 8f, r.top + 10f, r.right + 8f, r.bottom + 6f), 10f, 10f, shadowPaint);

        // Outer glowing aura
        float pulse = 0.6f + 0.4f * (float) Math.sin(timeSec * 5f);
        glowPaint.setStyle(Paint.Style.FILL);
        glowPaint.setShader(new RadialGradient(r.centerX(), r.centerY(), Math.max(r.width(), r.height()) * 0.7f,
                Color.argb((int) (75 * pulse), Color.red(border), Color.green(border), Color.blue(border)),
                Color.TRANSPARENT, Shader.TileMode.CLAMP));
        canvas.drawCircle(r.centerX(), r.centerY(), Math.max(r.width(), r.height()) * 0.7f, glowPaint);
        glowPaint.setShader(null);

        // Top Silver Terminals & Cooling Cap
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(new LinearGradient(r.left, r.top - 8f, r.right, r.top + 12f,
                Color.parseColor("#E3ECF7"), Color.parseColor("#6A7D96"), Shader.TileMode.CLAMP));
        float capW = r.width() * 0.24f;
        canvas.drawRoundRect(new RectF(r.left + r.width() * 0.16f, r.top - 7f, r.left + r.width() * 0.16f + capW, r.top + 4f), 3f, 3f, paint);
        canvas.drawRoundRect(new RectF(r.right - r.width() * 0.16f - capW, r.top - 7f, r.right - r.width() * 0.16f, r.top + 4f), 3f, 3f, paint);
        paint.setShader(null);

        // Main 3D Battery Body
        paint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom,
                Color.parseColor("#233A5E"), Color.parseColor("#0C182B"), Shader.TileMode.CLAMP));
        canvas.drawRoundRect(r, 10f, 10f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.6f);
        paint.setColor(border);
        canvas.drawRoundRect(r, 10f, 10f, paint);

        // Animated Live Energy Cells inside Battery (8 bars)
        int totalBars = 8;
        int filledBars = Math.max(1, Math.round((float) (hybridState.soc / 100.0) * totalBars));

        float pad = r.width() * 0.12f;
        float topArea = r.top + r.height() * 0.22f;
        float botArea = r.bottom - r.height() * 0.08f;
        float gap = 3.5f;
        float barH = (botArea - topArea - (totalBars - 1) * gap) / totalBars;

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < totalBars; i++) {
            int idxFromBot = totalBars - 1 - i;
            float by = topArea + i * (barH + gap);
            RectF br = new RectF(r.left + pad, by, r.right - pad, by + barH);

            if (idxFromBot < filledBars) {
                int cellColor = (idxFromBot < 2) ? Color.parseColor("#FF5252") :
                        (charging ? COLOR_GREEN_REGEN : COLOR_CYAN_BATT);
                paint.setColor(cellColor);

                // Moving energy wave (upwards on charge, downwards on discharge!)
                if (charging) {
                    float w = (float) Math.sin((animPhase * Math.PI * 2) - idxFromBot * 0.8);
                    paint.setAlpha((int) (170 + 85 * w));
                } else if (discharging) {
                    float w = (float) Math.sin((animPhase * Math.PI * 2) + idxFromBot * 0.8);
                    paint.setAlpha((int) (180 + 75 * w));
                }
            } else {
                paint.setColor(Color.parseColor("#14243D"));
                paint.setAlpha(255);
            }
            canvas.drawRoundRect(br, 3f, 3f, paint);
        }
        paint.setAlpha(255);

        // SOC % Header at top of Battery
        textPaint.setTextSize(r.height() * 0.12f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.format("%.0f%%", hybridState.soc), r.centerX(), r.top + r.height() * 0.16f, textPaint);

        // Label beside Battery
        textPaint.setTextSize(r.height() * 0.11f);
        textPaint.setColor(border);
        canvas.drawText("ВВБ", r.left - r.width() * 0.28f, r.top + r.height() * 0.20f, textPaint);
    }

    private void drawAllOemHighways(Canvas canvas) {
        HybridState.Mode m = hybridState.mode;

        boolean engToWheels = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean engToMotor = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST || m == HybridState.Mode.CHARGING_IDLE);
        boolean evDrive = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean regen = (m == HybridState.Mode.REGENERATION);
        boolean chargingIdle = (m == HybridState.Mode.CHARGING_IDLE);

        // Idle dark tracks
        drawOemTrack(canvas, pathEngToFrontSplitTop, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathEngToFrontSplitBot, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathMotorToFrontTop, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathMotorToFrontBot, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathBattToMotor, COLOR_TRACK_IDLE, false, false);

        if (engToWheels) {
            drawOemTrack(canvas, pathEngToFrontSplitTop, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToFrontSplitBot, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToRearSplitTop, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToRearSplitBot, COLOR_ORANGE_ICE, true, false);
        }
        if (engToMotor) {
            drawOemTrack(canvas, pathEngToMotor, COLOR_ORANGE_ICE, true, false);
        }

        if (evDrive) {
            drawOemTrack(canvas, pathBattToMotor, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToFrontTop, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToFrontBot, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToRearTop, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToRearBot, COLOR_YELLOW_EV, true, false);
        } else if (chargingIdle) {
            drawOemTrack(canvas, pathBattToMotor, COLOR_GREEN_REGEN, true, true);
        } else if (regen) {
            drawOemTrack(canvas, pathMotorToFrontTop, COLOR_GREEN_REGEN, true, true);
            drawOemTrack(canvas, pathMotorToFrontBot, COLOR_GREEN_REGEN, true, true);
            drawOemTrack(canvas, pathMotorToRearTop, COLOR_GREEN_REGEN, true, true);
            drawOemTrack(canvas, pathMotorToRearBot, COLOR_GREEN_REGEN, true, true);
            drawOemTrack(canvas, pathBattToMotor, COLOR_GREEN_REGEN, true, true);
        }
    }

    private void drawOemTrack(Canvas canvas, Path path, int color, boolean active, boolean reverse) {
        if (!active) {
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(4f);
            paint.setColor(color);
            paint.setPathEffect(null);
            canvas.drawPath(path, paint);
            return;
        }

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.BUTT);
        glowPaint.setStrokeWidth(16f);
        glowPaint.setColor(color);
        glowPaint.setAlpha(45);
        canvas.drawPath(path, glowPaint);

        float dashLen = 14f;
        float gapLen = 10f;
        float cycle = dashLen + gapLen;
        float phase = (reverse ? animPhase : (1.0f - animPhase)) * cycle * 3f;

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(8.5f);
        paint.setColor(color);
        paint.setPathEffect(new DashPathEffect(new float[]{dashLen, gapLen}, phase));
        canvas.drawPath(path, paint);
        paint.setPathEffect(null);

        pathMeasure.setPath(path, false);
        float len = pathMeasure.getLength();
        if (len > 20f) {
            float tipDist = reverse ? 4f : (len - 4f);
            if (pathMeasure.getPosTan(tipDist, pos, tan)) {
                float deg = (float) Math.toDegrees(Math.atan2(tan[1], tan[0]));
                if (reverse) deg += 180f;

                canvas.save();
                canvas.translate(pos[0], pos[1]);
                canvas.rotate(deg);

                arrowHeadPaint.setColor(color);
                Path head = new Path();
                head.moveTo(6f, 0f);
                head.lineTo(-10f, -9f);
                head.lineTo(-10f, 9f);
                head.close();
                canvas.drawPath(head, arrowHeadPaint);

                canvas.restore();
            }
        }
    }

    private void drawOemCarBody(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        RadialGradient grad = new RadialGradient(
                getWidth() * 0.5f, getHeight() * 0.5f, getWidth() * 0.55f,
                Color.parseColor("#1A4896"), Color.parseColor("#0B2045"),
                Shader.TileMode.CLAMP);
        paint.setShader(grad);
        canvas.drawRoundRect(carBody, 64f, 64f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(Color.parseColor("#3267BD"));
        canvas.drawRoundRect(carBody, 64f, 64f, paint);

        boolean regen = (hybridState.mode == HybridState.Mode.REGENERATION);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(regen ? Color.parseColor("#FF2E2E") : Color.parseColor("#5C1922"));
        float tlH = carBody.height() * 0.14f;
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.top + 22f, carBody.right + 2f, carBody.top + 22f + tlH), 3f, 3f, paint);
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.bottom - 22f - tlH, carBody.right + 2f, carBody.bottom - 22f), 3f, 3f, paint);
    }
                                 }
