package com.example.aura;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.View;

public class VoiceWaveView extends View {

    private Paint paint1, paint2, paint3;
    private float amplitude = 50f;

    private float phase = 0f;

    public VoiceWaveView(Context context) {
        super(context);
        init();
    }

    public VoiceWaveView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    private void init() {

        setLayerType(LAYER_TYPE_SOFTWARE, null); // Needed for glow

        paint1 = createPaint(255);
        paint2 = createPaint(150);
        paint3 = createPaint(80);
    }

    private Paint createPaint(int alpha) {
        Paint p = new Paint();
        p.setColor(0xFF00F2FF);
        p.setStrokeWidth(5f);
        p.setStyle(Paint.Style.STROKE);
        p.setAntiAlias(true);
        p.setAlpha(alpha);

        // 🔥 Glow effect
        p.setShadowLayer(25f, 0f, 0f, 0xFF00F2FF);

        return p;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);

        int width = getWidth();
        int height = getHeight();

        drawWave(canvas, paint1, amplitude, phase);
        drawWave(canvas, paint2, amplitude * 0.7f, phase + 30);
        drawWave(canvas, paint3, amplitude * 0.4f, phase + 60);

        phase += 6;
        invalidate();
    }

    private void drawWave(Canvas canvas, Paint paint, float amp, float phaseShift) {

        int width = getWidth();
        int height = getHeight();

        Path path = new Path();
        path.moveTo(0, height / 2);

        for (int x = 0; x < width; x++) {
            float y = (float) (height / 2 +
                    amp * Math.sin((x + phaseShift) * 2 * Math.PI / width));
            path.lineTo(x, y);
        }

        canvas.drawPath(path, paint);
    }

    public void setAmplitude(float amp) {
        this.amplitude = amp;
    }
}