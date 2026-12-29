
package com.example.neonava;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

public class WaveformView extends View {

    private final Paint wavePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Paint centerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    @Nullable
    private volatile byte[] waveform;

    private final float barWidth;
    private final float barGap;

    public WaveformView(
            @NonNull Context context,
            @Nullable AttributeSet attrs
    ) {
        super(context, attrs);

        barWidth = dp(3);
        barGap = dp(3);

        TypedValue value = new TypedValue();

        int waveColor = Color.CYAN;

        if (context.getTheme().resolveAttribute(
                android.R.attr.colorAccent,
                value,
                true
        )) {
            waveColor = value.data;
        }

        wavePaint.setColor(waveColor);

        wavePaint.setStrokeWidth(barWidth);

        wavePaint.setStrokeCap(Paint.Cap.ROUND);

        centerPaint.setColor(Color.GRAY);

        centerPaint.setStrokeWidth(dp(1));

        centerPaint.setAlpha(100);

        setContentDescription("نمایشگر موج صدای موسیقی");
    }

    // --------------------------------------------------
    // Receive waveform
    // --------------------------------------------------

    public void setWaveformData(@Nullable byte[] data) {

        waveform = data != null
                ? data.clone()
                : null;

        postInvalidate();
    }

    // --------------------------------------------------
    // Drawing
    // --------------------------------------------------

    @Override
    protected void onDraw(@NonNull Canvas canvas) {

        super.onDraw(canvas);

        float width = getWidth();
        float height = getHeight();

        if (width <= 0 || height <= 0) {
            return;
        }

        float centerY = height / 2f;

        // خط مرکزی
        canvas.drawLine(
                0,
                centerY,
                width,
                centerY,
                centerPaint
        );

        byte[] data = waveform;

        if (data == null || data.length == 0) {
            return;
        }

        float availableSpace = barWidth + barGap;

        int barCount = Math.max(
                1,
                (int) (width / availableSpace)
        );

        float bucketSize = (float) data.length / barCount;

        float maxHeight = height * 0.43f;

        for (int i = 0; i < barCount; i++) {

            int start = (int) (i * bucketSize);

            int end = Math.min(
                    data.length,
                    Math.max(start + 1, (int) ((i + 1) * bucketSize))
            );

            float peak = 0f;

            for (int j = start; j < end; j++) {

                int sample = data[j] & 0xFF;

                float amplitude =
                        Math.abs(sample - 128) / 128f;

                peak = Math.max(peak, amplitude);
            }

            float barHeight = Math.max(
                    dp(1),
                    peak * maxHeight
            );

            float x = i * availableSpace + barWidth / 2f;

            float top = centerY - barHeight;

            float bottom = centerY + barHeight;

            RectF rect = new RectF(
                    x - barWidth / 2f,
                    top,
                    x + barWidth / 2f,
                    bottom
            );

            canvas.drawRoundRect(
                    rect,
                    barWidth / 2f,
                    barWidth / 2f,
                    wavePaint
            );
        }
    }

    private float dp(float value) {

        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics()
        );
    }
}
