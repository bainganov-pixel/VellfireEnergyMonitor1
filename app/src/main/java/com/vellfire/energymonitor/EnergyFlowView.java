package com.vellfire.energymonitor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.Nullable;

public class EnergyFlowView extends View {

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint chevronPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap bmpEngine, bmpMotor, bmpWheel, bmpBattery;

    private HybridState hybridState = new HybridState();
    private float animPhase = 0f;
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
        init(context);
    }

    public EnergyFlowView(Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init(context);
    }

    public EnergyFlowView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(context);
    }

    private void init(Context context) {
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(true);
        textPaint.setShadowLayer(4f, 0f, 2f, Color.BLACK);

        chevronPaint.setStyle(Paint.Style.STROKE);
        chevronPaint.setStrokeCap(Paint.Cap.ROUND);
        chevronPaint.setStrokeJoin(Paint.Join.ROUND);

        bmpEngine = BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_3d_engine);
        bmpMotor = BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_3d_motor);
        bmpWheel = BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_3d_wheel);
        bmpBattery = BitmapFactory.decodeResource(context.getResources(), R.drawable.ic_3d_battery);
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

        // 4 3D Wheels
        float wheelSize = Math.min(w * 0.14f, h * 0.25f);
        frontAxleX = w * 0.19f;
        rearAxleX = w * 0.81f;

        wheelFL.set(frontAxleX - wheelSize * 0.52f, h * 0.02f, frontAxleX + wheelSize * 0.52f, h * 0.02f + wheelSize);
        wheelFR.set(frontAxleX - wheelSize * 0.52f, h * 0.98f - wheelSize, frontAxleX + wheelSize * 0.52f, h * 0.98f);
        wheelRL.set(rearAxleX - wheelSize * 0.52f, h * 0.02f, rearAxleX + wheelSize * 0.52f, h * 0.02f + wheelSize);
        wheelRR.set(rearAxleX - wheelSize * 0.52f, h * 0.98f - wheelSize, rearAxleX + wheelSize * 0.52f, h * 0.98f);

        // Engine (Top Front-Center)
        boxEngine.set(w * 0.28f, h * 0.06f, w * 0.43f, h * 0.41f);

        // Front Electric Motor (Bottom Front-Center)
        boxFrontMotor.set(w * 0.28f, h * 0.56f, w * 0.43f, h * 0.88f);

        // HV Battery (Dead Center)
        boxBattery.set(w * 0.46f, h * 0.21f, w * 0.59f, h * 0.77f);

        // Rear Electric Motor (E-Four)
        boxRearMotor.set(w * 0.63f, h * 0.34f, w * 0.76f, h * 0.65f);

        buildPaths();
    }

    private void buildPaths() {
        float midY = getHeight() * 0.50f;
        float flBottom = wheelFL.bottom - 12f;
        float frTop = wheelFR.top + 12f;
        float rlBottom = wheelRL.bottom - 12f;
        float rrTop = wheelRR.top + 12f;

        // Front Axle Split
        pathFrontAxleSplitTop.reset();
        pathFrontAxleSplitTop.moveTo(frontAxleX, midY);
        pathFrontAxleSplitTop.lineTo(frontAxleX, flBottom);

        pathFrontAxleSplitBot.reset();
        pathFrontAxleSplitBot.moveTo(frontAxleX, midY);
        pathFrontAxleSplitBot.lineTo(frontAxleX, frTop);

        // Engine -> Front Axle
        pathEngToFrontAxle.reset();
        pathEngToFrontAxle.moveTo(boxEngine.left + 10f, boxEngine.centerY());
        pathEngToFrontAxle.lineTo(frontAxleX, boxEngine.centerY());
        pathEngToFrontAxle.lineTo(frontAxleX, midY);

        // Engine -> Battery
        pathEngToBatt.reset();
        pathEngToBatt.moveTo(boxEngine.right - 10f, boxEngine.centerY());
        pathEngToBatt.lineTo(boxBattery.centerX(), boxEngine.centerY());
        pathEngToBatt.lineTo(boxBattery.centerX(), boxBattery.top + 12f);

        // Battery <-> Front Motor
        pathBattToFrontMot.reset();
        pathBattToFrontMot.moveTo(boxBattery.centerX(), boxBattery.bottom - 10f);
        pathBattToFrontMot.lineTo(boxBattery.centerX(), boxFrontMotor.centerY());
        pathBattToFrontMot.lineTo(boxFrontMotor.right - 10f, boxFrontMotor.centerY());

        // Front Motor <-> Front Axle
        pathFrontMotToAxle.reset();
        pathFrontMotToAxle.moveTo(boxFrontMotor.left + 10f, boxFrontMotor.centerY());
        pathFrontMotToAxle.lineTo(frontAxleX, boxFrontMotor.centerY());
        pathFrontMotToAxle.lineTo(frontAxleX, midY);

        // Battery <-> Rear Motor (E-Four)
        pathBattToRearMot.reset();
        pathBattToRearMot.moveTo(boxBattery.right - 10f, boxBattery.centerY());
        pathBattToRearMot.lineTo(boxRearMotor.left + 10f, boxRearMotor.centerY());

        // Rear Motor <-> Rear Axle
        pathRearMotToAxle.reset();
        pathRearMotToAxle.moveTo(boxRearMotor.right - 10f, boxRearMotor.centerY());
        pathRearMotToAxle.lineTo(rearAxleX, midY);

        // Rear Axle Split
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

        // 1. Background & Car Silhouette
        drawOemCarBody(canvas);

        // 2. Energy Flow Lines & Animated Chevrons
        drawAllEnergyFlows(canvas);

        // 3. Draw 3D Wheel Sprites with motion aura
        boolean moving = (hybridState.speed > 0 || (hybridState.isDemoMode &&
                hybridState.mode != HybridState.Mode.STOPPED &&
                hybridState.mode != HybridState.Mode.CHARGING_IDLE));

        drawSprite(canvas, bmpWheel, wheelFL, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelFR, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelRL, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelRR, moving ? getActiveFlowColor() : 0, moving);

        // 4. Draw 3D Engine Sprite
        boolean engActive = (hybridState.mode == HybridState.Mode.ENGINE_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);
        drawSprite(canvas, bmpEngine, boxEngine, engActive ? COLOR_AMBER : 0, false);

        textPaint.setTextSize(boxEngine.height() * 0.13f);
        textPaint.setColor(engActive ? COLOR_AMBER : Color.WHITE);
        String engLabel = engActive && hybridState.rpm > 0 ? "ДВС " + hybridState.rpm : "ДВС";
        canvas.drawText(engLabel, boxEngine.centerX(), boxEngine.bottom + boxEngine.height() * 0.10f, textPaint);

        // 5. Draw 3D Front Motor Sprite
        boolean frontMotActive = (hybridState.mode == HybridState.Mode.EV_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.REGENERATION ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);
        int motColor = (hybridState.mode == HybridState.Mode.REGENERATION) ? COLOR_GREEN : COLOR_CYAN;
        drawSprite(canvas, bmpMotor, boxFrontMotor, frontMotActive ? motColor : 0, false);

        textPaint.setTextSize(boxFrontMotor.height() * 0.13f);
        textPaint.setColor(frontMotActive ? motColor : Color.WHITE);
        canvas.drawText("Перед. мотор", boxFrontMotor.centerX(), boxFrontMotor.bottom + boxFrontMotor.height() * 0.11f, textPaint);

        // 6. Draw 3D Rear Motor Sprite (E-Four)
        boolean rearMotActive = (hybridState.mode == HybridState.Mode.EV_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.REGENERATION);
        drawSprite(canvas, bmpMotor, boxRearMotor, rearMotActive ? motColor : 0, false);

        textPaint.setTextSize(boxRearMotor.height() * 0.14f);
        textPaint.setColor(rearMotActive ? motColor : Color.WHITE);
        canvas.drawText("Задний мотор", boxRearMotor.centerX(), boxRearMotor.bottom + boxRearMotor.height() * 0.12f, textPaint);

        // 7. Draw 3D HV Battery Sprite + Live Energy Level Overlay
        drawBatterySpriteWithBars(canvas);

        postInvalidateOnAnimation();
    }

    private int getActiveFlowColor() {
        if (hybridState.mode == HybridState.Mode.REGENERATION) return COLOR_GREEN;
        if (hybridState.mode == HybridState.Mode.ENGINE_DRIVE || hybridState.mode == HybridState.Mode.HYBRID_ASSIST) return COLOR_AMBER;
        return COLOR_CYAN;
    }

    private void drawSprite(Canvas canvas, Bitmap bmp, RectF dst, int auraColor, boolean pulseWheel) {
        if (auraColor != 0) {
            float pulse = pulseWheel ? (0.5f + 0.5f * (float) Math.sin(animPhase * Math.PI * 2)) : 0.7f;
            float radius = Math.max(dst.width(), dst.height()) * 0.65f;
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setShader(new RadialGradient(
                    dst.centerX(), dst.centerY(), radius,
                    Color.argb((int) (85 * pulse), Color.red(auraColor), Color.green(auraColor), Color.blue(auraColor)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(dst.centerX(), dst.centerY(), radius, glowPaint);
            glowPaint.setShader(null);
        }

        if (bmp != null) {
            // Fit aspect ratio inside dst
            float bmpRatio = (float) bmp.getWidth() / bmp.getHeight();
            float dstRatio = dst.width() / dst.height();
            float dw = dst.width();
            float dh = dst.height();
            if (bmpRatio > dstRatio) {
                dh = dw / bmpRatio;
            } else {
                dw = dh * bmpRatio;
            }
            float l = dst.centerX() - dw / 2f;
            float t = dst.centerY() - dh / 2f;
            Rect srcRect = new Rect(0, 0, bmp.getWidth(), bmp.getHeight());
            RectF drawDst = new RectF(l, t, l + dw, t + dh);
            canvas.drawBitmap(bmp, srcRect, drawDst, bitmapPaint);
        }
    }

    private void drawBatterySpriteWithBars(Canvas canvas) {
        boolean charging = (hybridState.current < -0.5);
        int aura = charging ? COLOR_GREEN : COLOR_CYAN;

        drawSprite(canvas, bmpBattery, boxBattery, aura, false);

        // Draw crisp glowing SOC bars overlaid on the lower-front face of the 3D battery
        int totalBars = 6;
        int filledBars = Math.max(1, Math.round((float) (hybridState.soc / 100.0) * totalBars));

        float barW = boxBattery.width() * 0.44f;
        float barLeft = boxBattery.centerX() - barW * 0.35f;
        float barAreaTop = boxBattery.top + boxBattery.height() * 0.42f;
        float barAreaBot = boxBattery.bottom - boxBattery.height() * 0.14f;
        float gap = 3.5f;
        float barH = (barAreaBot - barAreaTop - (totalBars - 1) * gap) / totalBars;

        paint.setStyle(Paint.Style.FILL);
        for (int i = 0; i < totalBars; i++) {
            int idxFromBot = totalBars - 1 - i;
            float by = barAreaTop + i * (barH + gap);
            RectF r = new RectF(barLeft, by, barLeft + barW, by + barH);

            if (idxFromBot < filledBars) {
                paint.setColor((idxFromBot < 2) ? Color.parseColor("#FF5252") :
                        (charging ? COLOR_GREEN : COLOR_CYAN));
                if (charging) {
                    float wave = (float) Math.sin((animPhase * Math.PI * 2) - idxFromBot * 0.8);
                    paint.setAlpha((int) (185 + 70 * wave));
                }
            } else {
                paint.setColor(Color.parseColor("#182942"));
                paint.setAlpha(200);
            }
            canvas.drawRoundRect(r, 2.5f, 2.5f, paint);
        }
        paint.setAlpha(255);

        textPaint.setTextSize(boxBattery.height() * 0.10f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.format("ВВБ %.0f%%", hybridState.soc), boxBattery.centerX(),
                boxBattery.bottom + boxBattery.height() * 0.08f, textPaint);
    }

    private void drawOemCarBody(Canvas canvas) {
        paint.setStyle(Paint.Style.FILL);
        RadialGradient grad = new RadialGradient(
                getWidth() * 0.5f, getHeight() * 0.5f, getWidth() * 0.5f,
                Color.parseColor("#132F57"), Color.parseColor("#081324"),
                Shader.TileMode.CLAMP);
        paint.setShader(grad);
        canvas.drawRoundRect(carBody, 56f, 56f, paint);
        paint.setShader(null);

        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f);
        paint.setColor(Color.parseColor("#2A4C7D"));
        canvas.drawRoundRect(carBody, 56f, 56f, paint);

        paint.setStrokeWidth(1.5f);
        paint.setColor(Color.parseColor("#1E3C66"));
        RectF ws = new RectF(carBody.left + carBody.width() * 0.20f, carBody.top + 14f,
                carBody.left + carBody.width() * 0.34f, carBody.bottom - 14f);
        canvas.drawRoundRect(ws, 24f, 24f, paint);

        // Taillights glow on braking/regen
        boolean regen = (hybridState.mode == HybridState.Mode.REGENERATION);
        paint.setStyle(Paint.Style.FILL);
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

        drawFlowPath(canvas, pathEngToFrontAxle, engActive ? COLOR_AMBER : COLOR_TRACK_IDLE, engActive, false);
        drawFlowPath(canvas, pathEngToBatt, engCharge ? COLOR_AMBER : COLOR_TRACK_IDLE, engCharge, false);

        if (evAssist) {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_CYAN, true, false);
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_CYAN, true, false);
        } else if (regen) {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_GREEN, true, true);
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_GREEN, true, true);
        } else {
            drawFlowPath(canvas, pathBattToFrontMot, COLOR_TRACK_IDLE, false, false);
            drawFlowPath(canvas, pathFrontMotToAxle, COLOR_TRACK_IDLE, false, false);
        }

        int frontAxleColor = regen ? COLOR_GREEN : (engActive ? COLOR_AMBER : (evAssist ? COLOR_CYAN : COLOR_TRACK_IDLE));
        boolean frontAxleActive = (engActive || evAssist || regen);
        drawFlowPath(canvas, pathFrontAxleSplitTop, frontAxleColor, frontAxleActive, regen);
        drawFlowPath(canvas, pathFrontAxleSplitBot, frontAxleColor, frontAxleActive, regen);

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
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(active ? 8f : 5f);
        paint.setColor(color);
        paint.setAlpha(active ? 85 : 255);
        canvas.drawPath(path, paint);
        paint.setAlpha(255);

        if (!active) return;

        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStrokeWidth(18f);
        glowPaint.setColor(color);
        glowPaint.setAlpha(45);
        canvas.drawPath(path, glowPaint);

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
    }
