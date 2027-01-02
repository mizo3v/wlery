package com.my.gallery;
import android.app.Activity;
import android.content.ContentValues;
import android.graphics.*;
import android.net.Uri;
import android.view.MotionEvent;
import android.os.Bundle;
import android.provider.MediaStore;
import android.widget.*;
import java.io.OutputStream;

public class EditActivity extends Activity {
    private Bitmap original, current;
    private ImageView image;
    private boolean pen = false;
    private int colorAt = 0, widthAt = 1;
    private float lastX, lastY;
    private final java.util.ArrayDeque<Bitmap> undo = new java.util.ArrayDeque<>();
    private static final int[] COLORS = {Color.RED, Color.YELLOW, Color.GREEN, Color.BLUE, Color.WHITE, Color.BLACK};
    private static final String[] NAMES = {"Red", "Yellow", "Green", "Blue", "White", "Black"};
    private static final int[] WIDTHS = {4, 9, 20};
    private static final String[] SIZES = {"Thin", "Medium", "Thick"};

    public void onCreate(Bundle s) {
        super.onCreate(s);
        try {
            original = ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), getIntent().getData()), (d, info, src) -> {
                d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                int big = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                if (big > 4096) d.setTargetSampleSize((big + 4095) / 4096);
            });
        } catch (Exception e) { Toast.makeText(this, "Cannot open image", Toast.LENGTH_LONG).show(); finish(); return; }
        current = original;
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        image = new ImageView(this); image.setImageBitmap(current);
        root.addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout a = new LinearLayout(this), b = new LinearLayout(this);
        Media.button(a, "Rotate", v -> { Matrix m = new Matrix(); m.postRotate(90); transform(m); });
        Media.button(a, "Flip", v -> { Matrix m = new Matrix(); m.postScale(-1, 1); transform(m); });
        Media.button(a, "Square", v -> {
            int n = Math.min(current.getWidth(), current.getHeight());
            set(Bitmap.createBitmap(current, (current.getWidth() - n) / 2, (current.getHeight() - n) / 2, n, n));
        });
        Media.button(a, "B&W", v -> { ColorMatrix c = new ColorMatrix(); c.setSaturation(0); color(c); });
        Media.button(b, "Bright +", v -> bright(20));
        Media.button(b, "Bright −", v -> bright(-20));
        Media.button(b, "Reset", v -> set(original));
        Media.button(b, "Save", v -> save());
        LinearLayout c = new LinearLayout(this);
        Button[] t = new Button[3];
        t[0] = Media.button(c, "Pen: off", v -> { pen = !pen; t[0].setText(pen ? "Pen: on" : "Pen: off"); });
        t[1] = Media.button(c, NAMES[0], v -> { colorAt = (colorAt + 1) % COLORS.length; t[1].setText(NAMES[colorAt]); });
        t[2] = Media.button(c, SIZES[1], v -> { widthAt = (widthAt + 1) % WIDTHS.length; t[2].setText(SIZES[widthAt]); });
        Media.button(c, "Undo", v -> { if (!undo.isEmpty()) set(undo.pop()); });
        image.setOnTouchListener((v, e) -> draw(e));
        root.addView(c); root.addView(a); root.addView(b);
        setContentView(root);
    }

    private boolean draw(MotionEvent e) {
        if (!pen) return false;
        Matrix back = new Matrix();
        if (!image.getImageMatrix().invert(back)) return true;
        float[] p = {e.getX() - image.getPaddingLeft(), e.getY() - image.getPaddingTop()};
        back.mapPoints(p);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            if (undo.size() == 3) undo.removeLast();
            undo.push(current);
            set(current.copy(Bitmap.Config.ARGB_8888, true));
            lastX = p[0]; lastY = p[1];
        }
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(COLORS[colorAt]);
        paint.setStrokeCap(Paint.Cap.ROUND);
        // Width scales with the photo so strokes look the same on small and large pictures.
        paint.setStrokeWidth(WIDTHS[widthAt] * Math.max(current.getWidth(), current.getHeight()) / 1000f);
        new Canvas(current).drawLine(lastX, lastY, p[0], p[1], paint);
        lastX = p[0]; lastY = p[1];
        image.invalidate();
        return true;
    }

    private void set(Bitmap x) { current = x; image.setImageBitmap(x); }
    private void transform(Matrix m) { set(Bitmap.createBitmap(current, 0, 0, current.getWidth(), current.getHeight(), m, true)); }
    private void bright(float n) { color(new ColorMatrix(new float[]{1,0,0,0,n, 0,1,0,0,n, 0,0,1,0,n, 0,0,0,1,0})); }
    private void color(ColorMatrix c) {
        Bitmap out = Bitmap.createBitmap(current.getWidth(), current.getHeight(), Bitmap.Config.ARGB_8888);
        Paint p = new Paint(); p.setColorFilter(new ColorMatrixColorFilter(c));
        new Canvas(out).drawBitmap(current, 0, 0, p);
        set(out);
    }

    private void save() {
        ContentValues v = new ContentValues();
        v.put("_display_name", "edit_" + System.currentTimeMillis() + ".jpg");
        v.put("mime_type", "image/jpeg");
        v.put("relative_path", "Pictures/MyGallery");
        Uri u = getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
        try (OutputStream o = getContentResolver().openOutputStream(u)) {
            current.compress(Bitmap.CompressFormat.JPEG, 95, o);
            Toast.makeText(this, "Saved a copy in Pictures/MyGallery", Toast.LENGTH_LONG).show();
            finish();
        } catch (Exception e) { Toast.makeText(this, "Save failed", Toast.LENGTH_LONG).show(); }
    }
}
