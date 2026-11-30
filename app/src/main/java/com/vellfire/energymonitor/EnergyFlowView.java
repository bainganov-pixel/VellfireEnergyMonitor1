package com.vellfire.energymonitor;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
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
    private float rotorAngle = 0f;
    private long lastFrameTime = 0L;

    // Chassis & Wheels
    private final RectF carBody = new RectF();
    private final RectF windshield = new RectF();
    private final RectF rearGlass = new RectF();
    private final RectF wheelFL = new RectF();
    private final RectF wheelFR = new RectF();
    private final RectF wheelRL = new RectF();
    private final RectF wheelRR = new RectF();

    // Hybrid Component Boxes
    private final RectF boxEngine = new RectF();
    private final RectF boxMotor = new RectF();
    private final RectF boxInverter = new RectF();
    private final RectF boxBattery = new RectF();

    // Energy Flow Paths
    private final Path pathEngToWheelsFL = new Path();
    private final Path pathEngToWheelsFR = new Path();
    private final Path pathEngToInv = new Path();
    private final Path pathMotToWheelsFL = new Path();
    private final Path pathMotToWheelsFR = new Path();
    private final Path pathMotToInv = new Path();
    private final Path pathInvToBatt = new Path();

    private final PathMeasure pathMeasure = new PathMeasure();
    private final float[] pos = new float[2];
    private final float[] tan = new float[2];

    // Colors
    private final int COLOR_BG_BOX = Color.parseColor("#11192B");
    private final int COLOR_BOX_STROKE = Color.parseColor("#2A3B5C");
    private final int COLOR_CYAN = Color.parseColor("#00E5FF");
    private final int COLOR_AMBER = Color.parseColor("#FF9100");
    private final int COLOR_GREEN = Color.parseColor("#00E676");
    private final int COLOR_LINE_INACTIVE = Color.parseColor("#1B263B");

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

        subTextPaint.setColor(Color.parseColor("#8A9BB5"));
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

        // Top-down car silhouette (Front = Left, Rear = Right)
        carBody.set(w * 0.06f, h * 0.11f, w * 0.94f, h * 0.89f);
        windshield.set(w * 0.25f, h * 0.16f, w * 0.36f, h * 0.84f);
        rearGlass.set(w * 0.84f, h * 0.18f, w * 0.91f, h * 0.82f);

        // 4 Wheels protruding slightly from chassis
        float wheelW = w * 0.105f;
        float wheelH = h * 0.085f;
        float frontX = w * 0.15f;
        float rearX = w * 0.745f;

        wheelFL.set(frontX, h * 0.045f, frontX + wheelW, h * 0.045f + wheelH);
        wheelFR.set(frontX, h * 0.955f - wheelH, frontX + wheelW, h * 0.955f);
        wheelRL.set(rearX, h * 0.045f, rearX + wheelW, h * 0.045f + wheelH);
        wheelRR.set(rearX, h * 0.955f - wheelH, rearX + wheelW, h * 0.955f);

        // Engine (ДВС) - Front Top
        boxEngine.set(w * 0.12f, h * 0.20f, w * 0.32f, h * 0.45f);

        // Electric Motor (MG1/MG2) - Front Bottom
        boxMotor.set(w * 0.12f, h * 0.55f, w * 0.32f, h * 0.80f);

        // Inverter (Инвертор) - Center
        boxInverter.set(w * 0.39f, h * 0.37f, w * 0.54f, h * 0.63f);

        // HV Battery (ВВБ) - Rear Center
        boxBattery.set(w * 0.62f, h * 0.22f, w * 0.87f, h * 0.78f);

        buildEnergyPaths();
    }

    private void buildEnergyPaths() {
        // 1. Engine -> Front Wheels
        pathEngToWheelsFL.reset();
        pathEngToWheelsFL.moveTo(boxEngine.centerX(), boxEngine.top);
        pathEngToWheelsFL.lineTo(boxEngine.centerX(), wheelFL.bottom);

        pathEngToWheelsFR.reset();
        pathEngToWheelsFR.moveTo(boxEngine.left, boxEngine.centerY());
        pathEngToWheelsFR.cubicTo(
                boxEngine.left - 25f, boxEngine.centerY(),
                boxEngine.left - 25f, wheelFR.top - 10f,
                wheelFR.centerX(), wheelFR.top
        );

        // 2. Engine -> Inverter
        pathEngToInv.reset();
        pathEngToInv.moveTo(boxEngine.right, boxEngine.centerY());
        pathEngToInv.cubicTo(
                boxInverter.centerX(), boxEngine.centerY(),
                boxInverter.centerX(), boxEngine.centerY() + 10f,
                boxInverter.centerX(), boxInverter.top
        );

        // 3. Motor <-> Front Wheels
        pathMotToWheelsFR.reset();
        pathMotToWheelsFR.moveTo(boxMotor.centerX(), boxMotor.bottom);
        pathMotToWheelsFR.lineTo(boxMotor.centerX(), wheelFR.top);

        pathMotToWheelsFL.reset();
        pathMotToWheelsFL.moveTo(boxMotor.left, boxMotor.centerY());
        pathMotToWheelsFL.cubicTo(
                boxMotor.left - 35f, boxMotor.centerY(),
                boxMotor.left - 35f, wheelFL.bottom + 10f,
                wheelFL.centerX(), wheelFL.bottom
        );

        // 4. Motor <-> Inverter
        pathMotToInv.reset();
        pathMotToInv.moveTo(boxMotor.right, boxMotor.centerY());
        pathMotToInv.cubicTo(
                boxInverter.centerX(), boxMotor.centerY(),
                boxInverter.centerX(), boxMotor.centerY() - 10f,
                boxInverter.centerX(), boxInverter.bottom
        );

        // 5. Inverter <-> Battery
        pathInvToBatt.reset();
        pathInvToBatt.moveTo(boxInverter.right, boxInverter.centerY());
        pathInvToBatt.lineTo(boxBattery.left, boxBattery.centerY());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        long now = System.currentTimeMillis();
        float dt = (lastFrameTime == 0L) ? 0.016f : Math.min((now - lastFrameTime) / 1000f, 0.05f);
        lastFrameTime = now;

        // Dynamic speed factor based on vehicle speed / mode
        float flowSpeed = 0.65f;
        if (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) flowSpeed = 1.15f;
        else if (hybridState.mode == HybridState.Mode.REGENERATION) flowSpeed = 0.95f;
        else if (hybridState.mode == HybridState.Mode.STOPPED) flowSpeed = 0.25f;

        animPhase = (animPhase + dt * flowSpeed) % 1.0f;

        // Rotor spin speed depends on RPM/Speed
        float spinRate = (hybridState.rpm > 0) ? (hybridState.rpm / 15f) : (hybridState.speed > 0 ? 120f : 0f);
        if (hybridState.isDemoMode && hybridState.mode != HybridState.Mode.STOPPED) {
            spinRate = (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) ? 260f : 140f;
        }
        rotorAngle = (rotorAngle + dt * spinRate) % 360f;

        // 1. Draw Vehicle Top-Down Silhouette & Lights
        drawCarSilhouette(canvas);

        // 2. Draw Wheels (with motion indicator)
        drawWheels(canvas);

        // 3. Draw Curved Energy Flows with Animated Glowing Chevrons
        drawEnergyFlows(canvas);

        // 4. Draw Component Blocks
        drawEngineBox(canvas);
        drawMotorBox(canvas);
        drawInverterBox(canvas);
        drawBatteryBox(canvas);

        postInvalidateOnAnimation();
    }

    private void drawCarSilhouette(Canvas canvas) {
        // Outer body dark fill
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#0D1321"));
        canvas.drawRoundRect(carBody, 44f, 44f, paint);

        // Outer neon chassis outline
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3f);
        paint.setColor(Color.parseColor("#243452"));
        canvas.drawRoundRect(carBody, 44f, 44f, paint);

        // Subtle inner cabin / windshield outline
        paint.setStrokeWidth(1.5f);
        paint.setColor(Color.parseColor("#18253D"));
        canvas.drawRoundRect(windshield, 18f, 18f, paint);
        canvas.drawRoundRect(rearGlass, 12f, 12f, paint);

        // Headlights (Left side - glowing white/cyan)
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#90E0EF"));
        float hlW = 6f;
        float hlH = carBody.height() * 0.14f;
        canvas.drawRoundRect(carBody.left - 1f, carBody.top + carBody.height() * 0.12f,
                carBody.left + hlW, carBody.top + carBody.height() * 0.12f + hlH, 3f, 3f, paint);
        canvas.drawRoundRect(carBody.left - 1f, carBody.bottom - carBody.height() * 0.12f - hlH,
                carBody.left + hlW, carBody.bottom - carBody.height() * 0.12f, 3f, 3f, paint);

        // Taillights (Right side - glowing red, brighter when regenerating/braking)
        boolean braking = (hybridState.mode == HybridState.Mode.REGENERATION);
        paint.setColor(braking ? Color.parseColor("#FF2A2A") : Color.parseColor("#661A22"));
        canvas.drawRoundRect(carBody.right - hlW, carBody.top + carBody.height() * 0.13f,
                carBody.right + 1f, carBody.top + carBody.height() * 0.13f + hlH, 3f, 3f, paint);
        canvas.drawRoundRect(carBody.right - hlW, carBody.bottom - carBody.height() * 0.13f - hlH,
                carBody.right + 1f, carBody.bottom - carBody.height() * 0.13f, 3f, 3f, paint);

        if (braking) {
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setColor(Color.parseColor("#55FF2A2A"));
            canvas.drawCircle(carBody.right, carBody.top + carBody.height() * 0.20f, 18f, glowPaint);
            canvas.drawCircle(carBody.right, carBody.bottom - carBody.height() * 0.20f, 18f, glowPaint);
        }
    }

    private void drawWheels(Canvas canvas) {
        boolean moving = (hybridState.speed > 0 || (hybridState.isDemoMode &&
                hybridState.mode != HybridState.Mode.STOPPED &&
                hybridState.mode != HybridState.Mode.CHARGING_IDLE));

        int wheelStroke = Color.parseColor("#3B5075");
        if (hybridState.mode == HybridState.Mode.REGENERATION) {
            wheelStroke = COLOR_GREEN;
        } else if (moving) {
            wheelStroke = (hybridState.mode == HybridState.Mode.EV_DRIVE) ? COLOR_CYAN : COLOR_AMBER;
        }

        drawSingleWheel(canvas, wheelFL, wheelStroke, moving);
        drawSingleWheel(canvas, wheelFR, wheelStroke, moving);
        drawSingleWheel(canvas, wheelRL, Color.parseColor("#3B5075"), moving);
        drawSingleWheel(canvas, wheelRR, Color.parseColor("#3B5075"), moving);
    }

    private void drawSingleWheel(Canvas canvas, RectF rect, int strokeColor, boolean moving) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#0A0F1A"));
        canvas.drawRoundRect(rect, 8f, 8f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(strokeColor);
        canvas.drawRoundRect(rect, 8f, 8f, paint);

        // Moving tire tread animation
        if (moving) {
            paint.setStrokeWidth(2f);
            paint.setColor(strokeColor);
            paint.setAlpha(150);
            int treads = 3;
            float w = rect.width();
            for (int i = 0; i < treads; i++) {
                float offset = ((1.0f - animPhase) + (float) i / treads) % 1.0f;
                float tx = rect.left + 4f + offset * (w - 8f);
                canvas.drawLine(tx, rect.top + 3f, tx, rect.bottom - 3f, paint);
            }
            paint.setAlpha(255);
        }
    }

    private void drawEnergyFlows(Canvas canvas) {
        HybridState.Mode m = hybridState.mode;

        boolean engToWheels = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean engToInv = (m == HybridState.Mode.CHARGING_IDLE || m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);

        boolean motToWheels = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean wheelsToMot = (m == HybridState.Mode.REGENERATION);

        boolean invToMot = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean motToInv = (m == HybridState.Mode.REGENERATION);

        boolean battToInv = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean invToBatt = (m == HybridState.Mode.CHARGING_IDLE || m == HybridState.Mode.REGENERATION);

        // 1. Engine -> Wheels
        drawAnimatedPath(canvas, pathEngToWheelsFL, engToWheels ? COLOR_AMBER : COLOR_LINE_INACTIVE, engToWheels, false);
        drawAnimatedPath(canvas, pathEngToWheelsFR, engToWheels ? COLOR_AMBER : COLOR_LINE_INACTIVE, engToWheels, false);

        // 2. Engine -> Inverter
        drawAnimatedPath(canvas, pathEngToInv, engToInv ? COLOR_AMBER : COLOR_LINE_INACTIVE, engToInv, false);

        // 3. Motor <-> Wheels
        if (motToWheels) {
            drawAnimatedPath(canvas, pathMotToWheelsFL, COLOR_CYAN, true, false);
            drawAnimatedPath(canvas, pathMotToWheelsFR, COLOR_CYAN, true, false);
        } else if (wheelsToMot) {
            drawAnimatedPath(canvas, pathMotToWheelsFL, COLOR_GREEN, true, true);
            drawAnimatedPath(canvas, pathMotToWheelsFR, COLOR_GREEN, true, true);
        } else {
            drawAnimatedPath(canvas, pathMotToWheelsFL, COLOR_LINE_INACTIVE, false, false);
            drawAnimatedPath(canvas, pathMotToWheelsFR, COLOR_LINE_INACTIVE, false, false);
        }

        // 4. Motor <-> Inverter
        if (invToMot) {
            // Inverter -> Motor (reverse of pathMotToInv)
            drawAnimatedPath(canvas, pathMotToInv, COLOR_CYAN, true, true);
        } else if (motToInv) {
            // Motor -> Inverter
            drawAnimatedPath(canvas, pathMotToInv, COLOR_GREEN, true, false);
        } else {
            drawAnimatedPath(canvas, pathMotToInv, COLOR_LINE_INACTIVE, false, false);
        }

        // 5. Inverter <-> Battery
        if (battToInv) {
            // Battery -> Inverter (reverse of pathInvToBatt)
            drawAnimatedPath(canvas, pathInvToBatt, COLOR_CYAN, true, true);
        } else if (invToBatt) {
            // Inverter -> Battery
            drawAnimatedPath(canvas, pathInvToBatt, COLOR_GREEN, true, false);
        } else {
            drawAnimatedPath(canvas, pathInvToBatt, COLOR_LINE_INACTIVE, false, false);
        }
    }

    private void drawAnimatedPath(Canvas canvas, Path path, int color, boolean active, boolean reverse) {
        // Inactive or base track
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeWidth(active ? 5f : 3f);
        paint.setColor(color);
        paint.setAlpha(active ? 90 : 255);
        canvas.drawPath(path, paint);
        paint.setAlpha(255);

        if (!active) return;

        // Soft neon outer glow
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeWidth(16f);
        glowPaint.setColor(color);
        glowPaint.setAlpha(45);
        canvas.drawPath(path, glowPaint);

        // Measure path for animated chevrons (>>>)
        pathMeasure.setPath(path, false);
        float length = pathMeasure.getLength();
        if (length <= 0) return;

        int chevronCount = Math.max(2, (int) (length / 55f));
        float chevronSize = 9f;

        for (int i = 0; i < chevronCount; i++) {
            float frac = (animPhase + (float) i / chevronCount) % 1.0f;
            if (reverse) frac = 1.0f - frac;

            float dist = frac * length;
            if (pathMeasure.getPosTan(dist, pos, tan)) {
                float angleDeg = (float) Math.toDegrees(Math.atan2(tan[1], tan[0]));
                if (reverse) angleDeg += 180f;

                // Fade in/out at endpoints
                float edgeAlpha = Math.min(frac * 4f, (1f - frac) * 4f);
                edgeAlpha = Math.max(0.2f, Math.min(1f, edgeAlpha));

                canvas.save();
                canvas.translate(pos[0], pos[1]);
                canvas.rotate(angleDeg);

                // Glow behind chevron
                chevronPaint.setStrokeWidth(6f);
                chevronPaint.setColor(color);
                chevronPaint.setAlpha((int) (140 * edgeAlpha));
                drawChevronShape(canvas, chevronSize);

                // Crisp bright core chevron
                chevronPaint.setStrokeWidth(2.8f);
                chevronPaint.setColor(Color.WHITE);
                chevronPaint.setAlpha((int) (255 * edgeAlpha));
                drawChevronShape(canvas, chevronSize);

                canvas.restore();
            }
        }
    }

    private void drawChevronShape(Canvas canvas, float size) {
        Path p = new Path();
        p.moveTo(-size * 0.6f, -size * 0.7f);
        p.lineTo(size * 0.5f, 0f);
        p.lineTo(-size * 0.6f, size * 0.7f);
        canvas.drawPath(p, chevronPaint);
    }

    private void drawEngineBox(Canvas canvas) {
        boolean active = (hybridState.mode == HybridState.Mode.ENGINE_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);

        drawComponentBox(canvas, boxEngine, active ? COLOR_AMBER : COLOR_BOX_STROKE, active);

        // Spinning gear/fan indicator on left of engine box
        float iconX = boxEngine.left + boxEngine.height() * 0.30f;
        float iconY = boxEngine.centerY();
        float iconR = boxEngine.height() * 0.18f;
        drawSpinnerIcon(canvas, iconX, iconY, iconR, active ? COLOR_AMBER : Color.parseColor("#3E506E"), active);

        float textCx = boxEngine.centerX() + boxEngine.width() * 0.08f;
        textPaint.setTextSize(boxEngine.height() * 0.22f);
        textPaint.setColor(active ? COLOR_AMBER : Color.WHITE);
        canvas.drawText("ДВС 2.4L", textCx, boxEngine.top + boxEngine.height() * 0.42f, textPaint);

        subTextPaint.setTextSize(boxEngine.height() * 0.18f);
        String sub = active ? (hybridState.rpm > 0 ? hybridState.rpm + " RPM" : "РАБОТАЕТ") : "ОСТАНОВЛЕН";
        canvas.drawText(sub, textCx, boxEngine.top + boxEngine.height() * 0.74f, subTextPaint);
    }

    private void drawMotorBox(Canvas canvas) {
        boolean active = (hybridState.mode != HybridState.Mode.STOPPED);
        int color = (hybridState.mode == HybridState.Mode.REGENERATION) ? COLOR_GREEN :
                (active ? COLOR_CYAN : COLOR_BOX_STROKE);

        drawComponentBox(canvas, boxMotor, color, active);

        // Spinning motor rotor icon
        float iconX = boxMotor.left + boxMotor.height() * 0.30f;
        float iconY = boxMotor.centerY();
        float iconR = boxMotor.height() * 0.18f;
        drawSpinnerIcon(canvas, iconX, iconY, iconR, active ? color : Color.parseColor("#3E506E"), active);

        float textCx = boxMotor.centerX() + boxMotor.width() * 0.08f;
        textPaint.setTextSize(boxMotor.height() * 0.21f);
        textPaint.setColor(active ? color : Color.WHITE);
        canvas.drawText("МОТОР MG", textCx, boxMotor.top + boxMotor.height() * 0.42f, textPaint);

        subTextPaint.setTextSize(boxMotor.height() * 0.17f);
        String sub = "ОЖИДАНИЕ";
        if (hybridState.mode == HybridState.Mode.REGENERATION) sub = "ГЕНЕРАТОР";
        else if (hybridState.mode == HybridState.Mode.EV_DRIVE) sub = "ЭЛЕКТРОТЯГА";
        else if (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) sub = "ПОМОЩЬ ДВС";
        else if (hybridState.mode == HybridState.Mode.CHARGING_IDLE) sub = "ЗАРЯД ВВБ";
        canvas.drawText(sub, textCx, boxMotor.top + boxMotor.height() * 0.74f, subTextPaint);
    }

    private void drawInverterBox(Canvas canvas) {
        boolean active = (hybridState.mode != HybridState.Mode.STOPPED);
        int color = (hybridState.mode == HybridState.Mode.REGENERATION ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE) ? COLOR_GREEN :
                (active ? COLOR_CYAN : COLOR_BOX_STROKE);

        drawComponentBox(canvas, boxInverter, color, active);

        textPaint.setTextSize(boxInverter.height() * 0.18f);
        textPaint.setColor(active ? Color.WHITE : Color.parseColor("#8A9BB5"));
        canvas.drawText("ИНВЕРТОР", boxInverter.centerX(), boxInverter.centerY() - 4f, textPaint);

        subTextPaint.setTextSize(boxInverter.height() * 0.15f);
        String kw = String.format("%.1f кВт", Math.abs(hybridState.getPowerKw()));
        canvas.drawText(kw, boxInverter.centerX(), boxInverter.centerY() + boxInverter.height() * 0.24f, subTextPaint);
    }

    private void drawBatteryBox(Canvas canvas) {
        boolean charging = (hybridState.current < -0.5);
        boolean discharging = (hybridState.current > 0.5);
        boolean active = (charging || discharging);
        int strokeColor = charging ? COLOR_GREEN : (discharging ? COLOR_CYAN : COLOR_BOX_STROKE);

        drawComponentBox(canvas, boxBattery, strokeColor, active);

        float cx = boxBattery.centerX();
        float top = boxBattery.top;
        float h = boxBattery.height();

        // Title
        textPaint.setTextSize(h * 0.10f);
        textPaint.setColor(charging ? COLOR_GREEN : COLOR_CYAN);
        canvas.drawText("ВВБ БАТАРЕЯ", cx, top + h * 0.16f, textPaint);

        // Big SOC %
        textPaint.setTextSize(h * 0.25f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.format("%.1f%%", hybridState.soc), cx, top + h * 0.44f, textPaint);

        // Battery segments bar with animated pulse on charging/discharging
        float barW = boxBattery.width() * 0.84f;
        float barH = h * 0.14f;
        float barX = cx - barW / 2;
        float barY = top + h * 0.51f;

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.parseColor("#0A0F1A"));
        canvas.drawRoundRect(new RectF(barX, barY, barX + barW, barY + barH), 6f, 6f, paint);

        int totalSegments = 10;
        int activeSegments = (int) Math.round((hybridState.soc / 100.0) * totalSegments);
        float segGap = 4f;
        float segW = (barW - (totalSegments - 1) * segGap) / totalSegments;

        for (int i = 0; i < totalSegments; i++) {
            float sx = barX + i * (segW + segGap);
            RectF segRect = new RectF(sx, barY + 2.5f, sx + segW, barY + barH - 2.5f);
            if (i < activeSegments) {
                int segColor = (i < 2) ? Color.parseColor("#FF5252") :
                        (charging ? COLOR_GREEN : COLOR_CYAN);
                paint.setColor(segColor);

                // Subtle wave highlight across segments when charging
                if (charging) {
                    float wave = (float) Math.sin((animPhase * Math.PI * 2) - i * 0.6);
                    paint.setAlpha((int) (185 + 70 * wave));
                }
            } else {
                paint.setColor(Color.parseColor("#182338"));
                paint.setAlpha(255);
            }
            canvas.drawRoundRect(segRect, 3f, 3f, paint);
        }
        paint.setAlpha(255);

        // Subtitle: Voltage & Current
        subTextPaint.setTextSize(h * 0.10f);
        subTextPaint.setColor(Color.parseColor("#B0C4DE"));
        String telem = String.format("%.1f В  •  %+.1f А", hybridState.voltage, hybridState.current);
        canvas.drawText(telem, cx, top + h * 0.78f, subTextPaint);

        subTextPaint.setTextSize(h * 0.085f);
        subTextPaint.setColor(Color.parseColor("#8A9BB5"));
        canvas.drawText(String.format("Температура: %.1f °C", hybridState.batteryTemp), cx, top + h * 0.91f, subTextPaint);
    }

    private void drawSpinnerIcon(Canvas canvas, float cx, float cy, float r, int color, boolean active) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.2f);
        paint.setColor(color);
        canvas.drawCircle(cx, cy, r, paint);

        canvas.save();
        canvas.translate(cx, cy);
        if (active) {
            canvas.rotate(rotorAngle);
        }
        for (int i = 0; i < 3; i++) {
            canvas.drawLine(0, 0, r * 0.85f, 0, paint);
            canvas.rotate(120f);
        }
        canvas.restore();
    }

    private void drawComponentBox(Canvas canvas, RectF rect, int strokeColor, boolean active) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(COLOR_BG_BOX);
        canvas.drawRoundRect(rect, 14f, 14f, paint);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(active ? 3f : 1.5f);
        paint.setColor(strokeColor);
        canvas.drawRoundRect(rect, 14f, 14f, paint);

        if (active) {
            glowPaint.setStyle(Paint.Style.STROKE);
            glowPaint.setStrokeWidth(11f);
            glowPaint.setColor(strokeColor);
            glowPaint.setAlpha(40);
            canvas.drawRoundRect(rect, 14f, 14f, glowPaint);
        }
    }
}
