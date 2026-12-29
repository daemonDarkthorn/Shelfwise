package com.darkthornstudios.libraryscanner2.detection;

/** Immutable integer bounds in the coordinate space supplied by the OCR result. */
public final class TextBounds {

    private final int left;
    private final int top;
    private final int right;
    private final int bottom;

    public TextBounds(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    public int getLeft() { return left; }
    public int getTop() { return top; }
    public int getRight() { return right; }
    public int getBottom() { return bottom; }
    public int getWidth() { return right - left; }
    public int getHeight() { return bottom - top; }
    public float getCenterX() { return (left + right) >> 1; }
    public float getCenterY() { return (top + bottom) >> 1; }

    public TextBounds union(TextBounds other) {
        return new TextBounds(
                Math.min(left, other.left),
                Math.min(top, other.top),
                Math.max(right, other.right),
                Math.max(bottom, other.bottom));
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) return true;
        if (!(object instanceof TextBounds)) return false;
        TextBounds other = (TextBounds) object;
        return left == other.left && top == other.top
                && right == other.right && bottom == other.bottom;
    }

    @Override
    public int hashCode() {
        int result = left;
        result = 31 * result + top;
        result = 31 * result + right;
        result = 31 * result + bottom;
        return result;
    }

    @Override
    public String toString() {
        return "TextBounds{" + left + "," + top + "," + right + "," + bottom + '}';
    }
}
