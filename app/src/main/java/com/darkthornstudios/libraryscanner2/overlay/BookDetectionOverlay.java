package com.darkthornstudios.libraryscanner2.overlay;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Draws prepared immutable detection items; camera and tracking work stays outside this view. */
public final class BookDetectionOverlay extends View {

    private static final int NEW_COLOR = Color.rgb(0, 200, 83);
    private static final int ESTABLISHED_COLOR = Color.rgb(33, 150, 243);
    private static final int LABEL_TEXT_COLOR = Color.WHITE;
    private static final float LABEL_HORIZONTAL_PADDING_DP = 5f;
    private static final float LABEL_VERTICAL_PADDING_DP = 3f;

    private final Paint newBoundsPaint = createBoundsPaint(NEW_COLOR);
    private final Paint establishedBoundsPaint = createBoundsPaint(ESTABLISHED_COLOR);
    private final Paint labelBackgroundPaint = createLabelPaint();
    private final Paint labelTextPaint = createLabelTextPaint();
    private final float labelHorizontalPadding;
    private final float labelVerticalPadding;
    private List<DetectionOverlayItem> items = Collections.emptyList();

    public BookDetectionOverlay(Context context) {
        this(context, null);
    }

    public BookDetectionOverlay(Context context, AttributeSet attributes) {
        this(context, attributes, 0);
    }

    public BookDetectionOverlay(Context context, AttributeSet attributes, int defaultStyleAttribute) {
        super(context, attributes, defaultStyleAttribute);
        setWillNotDraw(false);
        labelHorizontalPadding = dp(LABEL_HORIZONTAL_PADDING_DP);
        labelVerticalPadding = dp(LABEL_VERTICAL_PADDING_DP);
    }

    /** Replaces the current frame's drawing data with a defensive immutable snapshot. */
    public void setItems(List<DetectionOverlayItem> newItems) {
        items = Collections.unmodifiableList(new ArrayList<>(newItems));
        invalidate();
    }

    public void clear() {
        if (!items.isEmpty()) {
            items = Collections.emptyList();
            invalidate();
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        for (int index = 0; index < items.size(); index++) {
            DetectionOverlayItem item = items.get(index);
            Paint boundsPaint = item.getState() == DetectionOverlayItem.DetectionState.NEW_CANDIDATE
                    ? newBoundsPaint : establishedBoundsPaint;
            canvas.drawRect(item.getLeft(), item.getTop(), item.getRight(), item.getBottom(), boundsPaint);

            String label = item.getTrackingLabel();
            float labelWidth = labelTextPaint.measureText(label) + labelHorizontalPadding * 2f;
            float labelHeight = labelTextPaint.getTextSize() + labelVerticalPadding * 2f;
            float labelLeft = item.getLeft();
            float labelTop = Math.max(0f, item.getTop() - labelHeight);
            canvas.drawRect(labelLeft, labelTop, labelLeft + labelWidth,
                    labelTop + labelHeight, labelBackgroundPaint);
            canvas.drawText(label, labelLeft + labelHorizontalPadding,
                    labelTop + labelVerticalPadding - labelTextPaint.ascent(), labelTextPaint);
        }
    }

    private Paint createBoundsPaint(int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(3f));
        return paint;
    }

    private Paint createLabelPaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL);
        return paint;
    }

    private Paint createLabelTextPaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(LABEL_TEXT_COLOR);
        paint.setTextSize(dp(14f));
        paint.setStyle(Paint.Style.FILL);
        return paint;
    }

    private float dp(float value) {
        return TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                getResources().getDisplayMetrics());
    }
}
