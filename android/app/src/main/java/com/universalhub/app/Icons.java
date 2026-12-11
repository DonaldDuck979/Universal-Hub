package com.universalhub.app;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;

/** Turns the TV's wide app logos into square icons for widgets and shortcuts. */
public final class Icons {
    private Icons() {}

    public static String mimeType(byte[] data) {
        if (data.length > 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8) return "image/jpeg";
        if (data.length > 3 && data[0] == 'G' && data[1] == 'I' && data[2] == 'F') return "image/gif";
        return "image/png";
    }

    /**
     * Square icon. The logo fills the center, and the edges are padded with the logo's
     * own background color so it looks like one tile.
     * @param inset fraction of the size kept free around the logo (adaptive icons need ~0.17)
     */
    public static Bitmap square(byte[] data, String name, int size, float inset, boolean rounded) {
        Bitmap logo = data == null ? null : BitmapFactory.decodeByteArray(data, 0, data.length);
        Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        RectF all = new RectF(0, 0, size, size);
        float radius = rounded ? size * 0.22f : 0;

        if (logo == null) {
            int hue = Math.abs(name.hashCode()) % 360;
            p.setColor(Color.HSVToColor(new float[]{hue, 0.6f, 0.75f}));
            c.drawRoundRect(all, radius, radius, p);
            p.setColor(Color.WHITE);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setTextSize(size * 0.42f);
            String letter = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
            c.drawText(letter, size / 2f, size / 2f - (p.descent() + p.ascent()) / 2, p);
            return out;
        }

        p.setColor(logo.getPixel(2, 2) | 0xFF000000);
        c.drawRoundRect(all, radius, radius, p);

        float box = size * (1 - 2 * inset);
        float scale = Math.min(box / logo.getWidth(), box / logo.getHeight());
        float w = logo.getWidth() * scale, h = logo.getHeight() * scale;
        RectF dst = new RectF((size - w) / 2, (size - h) / 2, (size + w) / 2, (size + h) / 2);
        c.drawBitmap(logo, null, dst, p);
        logo.recycle();
        return out;
    }
}
