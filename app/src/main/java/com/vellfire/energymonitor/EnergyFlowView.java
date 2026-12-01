package com.vellfire.energymonitor;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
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
    private final Paint arrowHeadPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private Bitmap bmpEngine, bmpMotor, bmpWheel, bmpBattery;

    private HybridState hybridState = new HybridState();
    private float animPhase = 0f;
    private long lastFrameTime = 0L;

    // Layout geometry matching classic Toyota OEM Energy Monitor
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
    // 1) Engine Highway (Orange)
    private final Path pathEngToFrontSplitTop = new Path();
    private final Path pathEngToFrontSplitBot = new Path();
    private final Path pathEngToMotor = new Path();
    private final Path pathEngToRearSplitTop = new Path();
    private final Path pathEngToRearSplitBot = new Path();

    // 2) Electric Highway (Yellow/Gold on drive, Emerald Green on regen)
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

        arrowHeadPaint.setStyle(Paint.Style.FILL_AND_STROKE);
        arrowHeadPaint.setStrokeJoin(Paint.Join.ROUND);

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

        // Blue OEM Car Body Silhouette
        carBody.set(w * 0.04f, h * 0.14f, w * 0.96f, h * 0.86f);

        // 4 3D Wheels
        float wheelSize = Math.min(w * 0.145f, h * 0.25f);
        frontAxleX = w * 0.27f;
        rearAxleX = w * 0.77f;

        wheelFL.set(frontAxleX - wheelSize * 0.52f, h * 0.02f, frontAxleX + wheelSize * 0.52f, h * 0.02f + wheelSize);
        wheelFR.set(frontAxleX - wheelSize * 0.52f, h * 0.98f - wheelSize, frontAxleX + wheelSize * 0.52f, h * 0.98f);
        wheelRL.set(rearAxleX - wheelSize * 0.52f, h * 0.02f, rearAxleX + wheelSize * 0.52f, h * 0.02f + wheelSize);
        wheelRR.set(rearAxleX - wheelSize * 0.52f, h * 0.98f - wheelSize, rearAxleX + wheelSize * 0.52f, h * 0.98f);

        // 1. Engine (Far Left, in front of front axle - exact OEM placement)
        boxEngine.set(w * 0.03f, h * 0.28f, w * 0.18f, h * 0.63f);

        // 2. Electric Motor (Bottom Center)
        boxMotor.set(w * 0.35f, h * 0.57f, w * 0.51f, h * 0.88f);

        // 3. HV Battery (Top Right-Center)
        boxBattery.set(w * 0.55f, h * 0.05f, w * 0.68f, h * 0.50f);

        buildOemPaths(w, h);
    }

    private void buildOemPaths(int w, int h) {
        float engOutX = boxEngine.right - 6f;
        float orangeY = h * 0.40f;   // Upper parallel highway (Engine)
        float yellowY = h * 0.49f;   // Lower parallel highway (Electric Motor)

        float flBottom = wheelFL.bottom - 10f;
        float frTop = wheelFR.top + 10f;
        float rlBottom = wheelRL.bottom - 10f;
        float rrTop = wheelRR.top + 10f;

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
        pathEngToMotor.lineTo(boxMotor.left - 8f, orangeY + 14f);
        pathEngToMotor.lineTo(boxMotor.left - 8f, boxMotor.centerY());
        pathEngToMotor.lineTo(boxMotor.left + 8f, boxMotor.centerY());

        pathEngToRearSplitTop.reset();
        pathEngToRearSplitTop.moveTo(engOutX, orangeY);
        pathEngToRearSplitTop.lineTo(rearOrangeX, orangeY);
        pathEngToRearSplitTop.lineTo(rearOrangeX, rlBottom);

        pathEngToRearSplitBot.reset();
        pathEngToRearSplitBot.moveTo(engOutX, orangeY);
        pathEngToRearSplitBot.lineTo(rearOrangeX, orangeY);
        pathEngToRearSplitBot.lineTo(rearOrangeX, rrTop);

        // --- YELLOW/GREEN ELECTRIC HIGHWAYS ---
        float battLeft = boxBattery.left + 8f;
        float battBotY = boxBattery.bottom - 16f;
        float motTopY = boxMotor.top + 8f;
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

        float flowSpeed = 0.75f;
        if (hybridState.mode == HybridState.Mode.HYBRID_ASSIST) flowSpeed = 1.25f;
        else if (hybridState.mode == HybridState.Mode.REGENERATION) flowSpeed = 1.05f;
        else if (hybridState.mode == HybridState.Mode.STOPPED) flowSpeed = 0.25f;

        animPhase = (animPhase + dt * flowSpeed) % 1.0f;

        // 1. Blue OEM Car Chassis
        drawOemCarBody(canvas);

        // 2. Parallel Segmented OEM Energy Highways
        drawAllOemHighways(canvas);

        // 3. Draw 4 3D Wheels
        boolean moving = (hybridState.speed > 0 || (hybridState.isDemoMode &&
                hybridState.mode != HybridState.Mode.STOPPED &&
                hybridState.mode != HybridState.Mode.CHARGING_IDLE));

        drawSprite(canvas, bmpWheel, wheelFL, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelFR, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelRL, moving ? getActiveFlowColor() : 0, moving);
        drawSprite(canvas, bmpWheel, wheelRR, moving ? getActiveFlowColor() : 0, moving);

        // 4. Draw 3D Engine (Far Left)
        boolean engActive = (hybridState.mode == HybridState.Mode.ENGINE_DRIVE ||
                hybridState.mode == HybridState.Mode.HYBRID_ASSIST ||
                hybridState.mode == HybridState.Mode.CHARGING_IDLE);
        drawSprite(canvas, bmpEngine, boxEngine, engActive ? COLOR_ORANGE_ICE : 0, false);

        textPaint.setTextSize(boxEngine.height() * 0.14f);
        textPaint.setColor(engActive ? COLOR_ORANGE_ICE : Color.WHITE);
        String engLabel = engActive && hybridState.rpm > 0 ? "ДВС " + hybridState.rpm : "ДВС";
        canvas.drawText(engLabel, boxEngine.centerX(), boxEngine.bottom + boxEngine.height() * 0.12f, textPaint);

        // 5. Draw 3D Electric Motor (Bottom Center)
        boolean motActive = (hybridState.mode != HybridState.Mode.STOPPED);
        int motColor = (hybridState.mode == HybridState.Mode.REGENERATION) ? COLOR_GREEN_REGEN : COLOR_YELLOW_EV;
        drawSprite(canvas, bmpMotor, boxMotor, motActive ? motColor : 0, false);

        textPaint.setTextSize(boxMotor.height() * 0.13f);
        textPaint.setColor(motActive ? motColor : Color.WHITE);
        canvas.drawText("Электромотор", boxMotor.centerX(), boxMotor.bottom + boxMotor.height() * 0.10f, textPaint);

        // 6. Draw 3D HV Battery (Top Right-Center)
        drawBatterySpriteWithBars(canvas);

        postInvalidateOnAnimation();
    }

    private int getActiveFlowColor() {
        if (hybridState.mode == HybridState.Mode.REGENERATION) return COLOR_GREEN_REGEN;
        if (hybridState.mode == HybridState.Mode.ENGINE_DRIVE || hybridState.mode == HybridState.Mode.HYBRID_ASSIST) return COLOR_ORANGE_ICE;
        return COLOR_YELLOW_EV;
    }

    private void drawAllOemHighways(Canvas canvas) {
        HybridState.Mode m = hybridState.mode;

        boolean engToWheels = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean engToMotor = (m == HybridState.Mode.ENGINE_DRIVE || m == HybridState.Mode.HYBRID_ASSIST || m == HybridState.Mode.CHARGING_IDLE);
        boolean evDrive = (m == HybridState.Mode.EV_DRIVE || m == HybridState.Mode.HYBRID_ASSIST);
        boolean regen = (m == HybridState.Mode.REGENERATION);
        boolean chargingIdle = (m == HybridState.Mode.CHARGING_IDLE);

        // Draw idle background tracks softly so layout is always clear
        drawOemTrack(canvas, pathEngToFrontSplitTop, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathEngToFrontSplitBot, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathMotorToFrontTop, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathMotorToFrontBot, COLOR_TRACK_IDLE, false, false);
        drawOemTrack(canvas, pathBattToMotor, COLOR_TRACK_IDLE, false, false);

        // Active Orange Engine Flows
        if (engToWheels) {
            drawOemTrack(canvas, pathEngToFrontSplitTop, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToFrontSplitBot, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToRearSplitTop, COLOR_ORANGE_ICE, true, false);
            drawOemTrack(canvas, pathEngToRearSplitBot, COLOR_ORANGE_ICE, true, false);
        }
        if (engToMotor) {
            drawOemTrack(canvas, pathEngToMotor, COLOR_ORANGE_ICE, true, false);
        }

        // Active Yellow/Green Electric Motor <-> Battery & Wheels Flows
        if (evDrive) {
            drawOemTrack(canvas, pathBattToMotor, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToFrontTop, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToFrontBot, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToRearTop, COLOR_YELLOW_EV, true, false);
            drawOemTrack(canvas, pathMotorToRearBot, COLOR_YELLOW_EV, true, false);
        } else if (chargingIdle) {
            // Motor generates power back to Battery
            drawOemTrack(canvas, pathBattToMotor, COLOR_GREEN_REGEN, true, true);
        } else if (regen) {
            // Wheels -> Motor -> Battery (Green)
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

        // Outer soft glow
        glowPaint.setStyle(Paint.Style.STROKE);
        glowPaint.setStrokeCap(Paint.Cap.BUTT);
        glowPaint.setStrokeWidth(16f);
        glowPaint.setColor(color);
        glowPaint.setAlpha(45);
        canvas.drawPath(path, glowPaint);

        // Animated segmented blocks (Toyota OEM look: ▪ ▪ ▪ ▪ ▶)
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

        // Draw crisp glowing arrowhead at destination end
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

    private void drawSprite(Canvas canvas, Bitmap bmp, RectF dst, int auraColor, boolean pulseWheel) {
        if (auraColor != 0) {
            float pulse = pulseWheel ? (0.5f + 0.5f * (float) Math.sin(animPhase * Math.PI * 2)) : 0.7f;
            float radius = Math.max(dst.width(), dst.height()) * 0.65f;
            glowPaint.setStyle(Paint.Style.FILL);
            glowPaint.setShader(new RadialGradient(
                    dst.centerX(), dst.centerY(), radius,
                    Color.argb((int) (80 * pulse), Color.red(auraColor), Color.green(auraColor), Color.blue(auraColor)),
                    Color.TRANSPARENT, Shader.TileMode.CLAMP));
            canvas.drawCircle(dst.centerX(), dst.centerY(), radius, glowPaint);
            glowPaint.setShader(null);
        }

        if (bmp != null) {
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
        int aura = charging ? COLOR_GREEN_REGEN : COLOR_CYAN_BATT;

        drawSprite(canvas, bmpBattery, boxBattery, aura, false);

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
                        (charging ? COLOR_GREEN_REGEN : COLOR_CYAN_BATT));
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

        textPaint.setTextSize(boxBattery.height() * 0.11f);
        textPaint.setColor(Color.WHITE);
        canvas.drawText(String.format("ВВБ %.0f%%", hybridState.soc),
                boxBattery.left - boxBattery.width() * 0.35f,
                boxBattery.top + boxBattery.height() * 0.25f, textPaint);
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

        // Taillights glow on braking/regen
        boolean regen = (hybridState.mode == HybridState.Mode.REGENERATION);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(regen ? Color.parseColor("#FF2E2E") : Color.parseColor("#5C1922"));
        float tlH = carBody.height() * 0.14f;
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.top + 22f, carBody.right + 2f, carBody.top + 22f + tlH), 3f, 3f, paint);
        canvas.drawRoundRect(new RectF(carBody.right - 6f, carBody.bottom - 22f - tlH, carBody.right + 2f, carBody.bottom - 22f), 3f, 3f, paint);
    }
    }
