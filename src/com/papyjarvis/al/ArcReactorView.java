package com.papyjarvis.al;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

public class ArcReactorView extends View {

    public enum State { STANDBY, LISTENING, THINKING, SPEAKING, ALERT }

    public interface OnNodeClickListener {
        void onNodeClick(String nodeId);
    }

    public interface OnCoreClickListener {
        void onCoreClick();
    }

    private static final String[] NODES = {"NEURAL", "ROOT", "VISION", "MEMORY", "TOOLS", "VOICE"};

    private State state = State.STANDBY;
    private String activeNode = null;
    private float angleOuter = 0f;
    private float angleMid = 0f;
    private float orbitAngle = 0f;
    private float pulsePhase = 0f;
    private float audioLevel = 0f;

    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint webPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodeBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodeStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint nodeTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint particlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF oval = new RectF();

    private final float[] nodeX = new float[NODES.length];
    private final float[] nodeY = new float[NODES.length];
    private float lastCx = 0f, lastCy = 0f, lastCoreR = 40f, lastNodeR = 24f;

    private OnNodeClickListener nodeClickListener;
    private OnCoreClickListener coreClickListener;

    public ArcReactorView(Context context) {
        super(context);
        init();
    }

    public ArcReactorView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {
        ringPaint.setStyle(Paint.Style.STROKE);
        ringPaint.setStrokeCap(Paint.Cap.ROUND);
        glowPaint.setStyle(Paint.Style.STROKE);
        corePaint.setStyle(Paint.Style.FILL);
        webPaint.setStyle(Paint.Style.STROKE);
        webPaint.setStrokeWidth(2f);
        nodeBgPaint.setStyle(Paint.Style.FILL);
        nodeStrokePaint.setStyle(Paint.Style.STROKE);
        nodeStrokePaint.setStrokeWidth(2.5f);
        nodeTextPaint.setColor(Color.parseColor("#ECFDF5"));
        nodeTextPaint.setTypeface(Typeface.MONOSPACE);
        nodeTextPaint.setFakeBoldText(true);
        nodeTextPaint.setTextAlign(Paint.Align.CENTER);
        particlePaint.setStyle(Paint.Style.FILL);
    }

    public void setOnNodeClickListener(OnNodeClickListener l) {
        this.nodeClickListener = l;
    }

    public void setOnCoreClickListener(OnCoreClickListener l) {
        this.coreClickListener = l;
    }

    public void setState(State newState) {
        this.state = newState;
        if (newState == State.STANDBY) {
            this.activeNode = null;
            this.audioLevel = 0f;
        }
        invalidate();
    }

    public void setAudioLevel(float level) {
        float clamped = Math.max(0f, Math.min(1f, level));
        this.audioLevel = this.audioLevel * 0.45f + clamped * 0.55f;
        invalidate();
    }

    public void setActiveNode(String nodeId) {
        this.activeNode = nodeId;
        invalidate();
    }

    public State getState() {
        return state;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        float cx = w / 2f;
        float cy = h / 2f;
        float minDim = Math.min(w, h);
        float coreMaxR = minDim * 0.24f;
        float orbitR = minDim * 0.40f;
        float nodeR = Math.max(22f, minDim * 0.088f);

        lastCx = cx;
        lastCy = cy;
        lastCoreR = coreMaxR;
        lastNodeR = nodeR;

        int primary = Color.parseColor("#7CFF9B");
        int secondary = Color.parseColor("#2DD4BF");
        float speed = 1.0f;

        switch (state) {
            case LISTENING:
                primary = Color.parseColor("#A7F3D0");
                secondary = Color.parseColor("#34D399");
                speed = 2.4f;
                break;
            case THINKING:
                primary = Color.parseColor("#86EFAC");
                secondary = Color.parseColor("#FDE68A");
                speed = 3.4f;
                break;
            case SPEAKING:
                primary = Color.parseColor("#7CFF9B");
                secondary = Color.parseColor("#5EEAD4");
                speed = 2.8f;
                break;
            case ALERT:
                primary = Color.parseColor("#FB7185");
                secondary = Color.parseColor("#F59E0B");
                speed = 3.2f;
                break;
            default:
                break;
        }

        angleOuter = (angleOuter + 0.8f * speed) % 360f;
        angleMid = (angleMid - 1.3f * speed) % 360f;
        orbitAngle = (orbitAngle + 0.18f * speed) % 360f;
        pulsePhase = (pulsePhase + 0.08f * speed) % ((float) (Math.PI * 2));
        float pulse = (float) (0.5 + 0.5 * Math.sin(pulsePhase));

        for (int i = 0; i < NODES.length; i++) {
            double rad = Math.toRadians(orbitAngle + i * (360.0 / NODES.length) - 90.0);
            nodeX[i] = cx + (float) Math.cos(rad) * orbitR;
            nodeY[i] = cy + (float) Math.sin(rad) * orbitR;
        }

        for (int i = 0; i < NODES.length; i++) {
            boolean isAct = NODES[i].equals(activeNode);
            webPaint.setColor(isAct ? Color.parseColor("#FDE68A") : secondary);
            webPaint.setAlpha(isAct ? 210 : 75);
            webPaint.setStrokeWidth(isAct ? 3.5f : 1.8f);
            canvas.drawLine(cx, cy, nodeX[i], nodeY[i], webPaint);

            int next = (i + 1) % NODES.length;
            webPaint.setColor(primary);
            webPaint.setAlpha(45);
            webPaint.setStrokeWidth(1.4f);
            canvas.drawLine(nodeX[i], nodeY[i], nodeX[next], nodeY[next], webPaint);
        }

        for (int p = 0; p < 14; p++) {
            double pRad = Math.toRadians(angleOuter * 1.4f + p * (360.0/14.0));
            float pr = coreMaxR * (1.08f + 0.12f * (p % 3 == 0 ? 1 : 0));
            float px = cx + (float) Math.cos(pRad) * pr;
            float py = cy + (float) Math.sin(pRad) * pr;
            particlePaint.setColor(p % 3 == 0 ? Color.parseColor("#FDE68A") : (p % 2 == 0 ? primary : secondary));
            particlePaint.setAlpha(110 + (int) (90 * pulse));
            canvas.drawCircle(px, py, p % 3 == 0 ? 3.6f : 2.4f, particlePaint);
        }

        // organic leaf veins around the core
        ringPaint.setColor(Color.parseColor("#34D399"));
        ringPaint.setAlpha(70);
        ringPaint.setStrokeWidth(2.2f);
        float leafR = coreMaxR * 0.86f;
        oval.set(cx - leafR, cy - leafR, cx + leafR, cy + leafR);
        for (int i = 0; i < 6; i++) {
            canvas.drawArc(oval, orbitAngle * 0.6f + i * 60f, 24f, false, ringPaint);
        }

        glowPaint.setColor(primary);
        glowPaint.setAlpha((int) (28 + 40 * pulse));
        glowPaint.setStrokeWidth(coreMaxR * 0.18f);
        canvas.drawCircle(cx, cy, coreMaxR * 0.88f, glowPaint);

        ringPaint.setColor(primary);
        ringPaint.setAlpha(190);
        ringPaint.setStrokeWidth(4.5f);
        oval.set(cx - coreMaxR, cy - coreMaxR, cx + coreMaxR, cy + coreMaxR);
        for (int i = 0; i < 4; i++) {
            canvas.drawArc(oval, angleOuter + i * 90f, 58f, false, ringPaint);
        }

        float rMid = coreMaxR * 0.66f;
        ringPaint.setColor(secondary);
        ringPaint.setAlpha(200);
        ringPaint.setStrokeWidth(5.5f);
        oval.set(cx - rMid, cy - rMid, cx + rMid, cy + rMid);
        for (int i = 0; i < 3; i++) {
            canvas.drawArc(oval, angleMid + i * 120f, 82f, false, ringPaint);
        }

        float rCore = coreMaxR * (0.34f + 0.08f * pulse + 0.22f * audioLevel);
        corePaint.setColor(primary);
        corePaint.setAlpha((int) (70 + 55 * audioLevel));
        canvas.drawCircle(cx, cy, rCore * (1.35f + 0.25f * audioLevel), corePaint);
        corePaint.setAlpha(185);
        canvas.drawCircle(cx, cy, rCore, corePaint);
        corePaint.setColor(Color.WHITE);
        corePaint.setAlpha(210);
        canvas.drawCircle(cx, cy, rCore * 0.45f, corePaint);

        nodeTextPaint.setTextSize(Math.max(18f, nodeR * 0.44f));
        for (int i = 0; i < NODES.length; i++) {
            boolean isAct = NODES[i].equals(activeNode);
            float r = isAct ? nodeR * (1.12f + 0.06f * pulse) : nodeR;

            nodeBgPaint.setColor(Color.parseColor(isAct ? "#55365A24" : "#3314271F"));
            canvas.drawCircle(nodeX[i], nodeY[i], r, nodeBgPaint);

            nodeStrokePaint.setColor(isAct ? Color.parseColor("#FDE68A") : primary);
            nodeStrokePaint.setAlpha(isAct ? 235 : 150);
            nodeStrokePaint.setStrokeWidth(isAct ? 4f : 2.2f);
            canvas.drawCircle(nodeX[i], nodeY[i], r, nodeStrokePaint);

            nodeTextPaint.setColor(Color.parseColor(isAct ? "#FFFBEA" : "#A7F3D0"));
            float textY = nodeY[i] - ((nodeTextPaint.descent() + nodeTextPaint.ascent()) / 2f);
            canvas.drawText(NODES[i], nodeX[i], textY, nodeTextPaint);
        }

        postInvalidateDelayed(25);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_UP) {
            float tx = event.getX();
            float ty = event.getY();

            for (int i = 0; i < NODES.length; i++) {
                float dx = tx - nodeX[i];
                float dy = ty - nodeY[i];
                if (Math.hypot(dx, dy) <= lastNodeR * 1.35f) {
                    if (nodeClickListener != null) {
                        nodeClickListener.onNodeClick(NODES[i]);
                    }
                    return true;
                }
            }

            if (Math.hypot(tx - lastCx, ty - lastCy) <= lastCoreR * 1.15f) {
                if (coreClickListener != null) {
                    coreClickListener.onCoreClick();
                }
                return true;
            }
        }
        return event.getAction() == MotionEvent.ACTION_DOWN || super.onTouchEvent(event);
    }
}
