package cn.qsd.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

/** Native animated version of the 0.15 built-in lakeside programme. */
final class ProgramView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private boolean playing;
    private long started, elapsed;

    ProgramView(Context context) { super(context); }

    void setPlaying(boolean next) {
        if (playing == next) return;
        if (playing) elapsed += SystemClock.elapsedRealtime() - started;
        else started = SystemClock.elapsedRealtime();
        playing = next;
        invalidate();
    }

    private void polygon(Canvas canvas, int color, float... points) {
        Path path = new Path();
        path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        path.close();
        paint.setColor(color);
        canvas.drawPath(path, paint);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.save();
        canvas.scale(getWidth() / 1600f, getHeight() / 900f);
        paint.setShader(new LinearGradient(0, 0, 0, 490, 0xff477e90, 0xffffbe89, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 1600, 500, paint);
        paint.setShader(new LinearGradient(0, 490, 0, 900, 0xff9caca1, 0xff164356, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 495, 1600, 900, paint);
        paint.setShader(null);
        paint.setColor(0xffffeac0);
        canvas.drawCircle(1130, 305, 94, paint);
        polygon(canvas, 0xff607c82, 0, 495, 0, 272, 176, 330, 340, 187, 530, 356, 810, 251,
            940, 345, 1010, 324, 1230, 435, 1550, 168, 1600, 232, 1600, 495);
        polygon(canvas, 0xff365662, 0, 500, 0, 150, 210, 270, 380, 373, 450, 352, 730, 496);
        polygon(canvas, 0xff365662, 1600, 500, 1600, 270, 1450, 338, 1380, 331, 1190, 476, 950, 500);
        polygon(canvas, 0xff163d46, 0, 533, 0, 300, 165, 405, 220, 393, 509, 515);
        polygon(canvas, 0xff163d46, 1600, 546, 1600, 353, 1290, 517);
        paint.setColor(0xfff1c796);
        paint.setStrokeWidth(4);
        for (int i = 0; i < 7; i++) {
            float y = 508 + i * 18;
            float w = 74 + i * 22;
            canvas.drawLine(1130 - w / 2, y, 1130 + w / 2, y, paint);
        }
        long time = elapsed + (playing ? SystemClock.elapsedRealtime() - started : 0);
        canvas.save();
        canvas.translate((time % 65000) * 1550f / 65000f - 80, 0);
        polygon(canvas, 0xff14323b, 0, 578, 125, 578, 101, 594, 20, 594);
        polygon(canvas, 0xff14323b, 65, 574, 65, 440, 8, 568);
        polygon(canvas, 0xff14323b, 72, 469, 102, 568, 72, 568);
        canvas.restore();
        polygon(canvas, 0xff0c2b35, 0, 700, 160, 748, 310, 782, 490, 900, 0, 900);
        polygon(canvas, 0xff0c2b35, 1600, 645, 1470, 710, 1325, 785, 1260, 900, 1600, 900);
        paint.setShader(new LinearGradient(0, 540, 0, 900, 0x000a1c24, 0xdd071b22, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 540, 1600, 900, paint);
        paint.setShader(null);
        canvas.restore();
        if (playing) postInvalidateOnAnimation();
    }
}
