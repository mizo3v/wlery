package com.my.gallery;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.util.Size;
import android.view.*;
import android.widget.*;

public class ViewerActivity extends Activity {
    private int pos;
    private ImageView image;
    private VideoView video;
    private Button fav, edit;
    private GestureDetector swipe;

    public void onCreate(Bundle s) {
        super.onCreate(s);
        if (Media.shown.isEmpty()) { finish(); return; }
        pos = getIntent().getIntExtra("pos", 0);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        FrameLayout stage = new FrameLayout(this);
        image = new ImageView(this);
        video = new VideoView(this);
        stage.addView(image, -1, -1);
        stage.addView(video, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
        MediaController mc = new MediaController(this); mc.setAnchorView(video); video.setMediaController(mc);
        root.addView(stage, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout bar = new LinearLayout(this);
        Media.button(bar, "◀", v -> move(-1));
        fav = Media.button(bar, "♡", v -> {
            String k = "" + Media.shown.get(pos).id;
            boolean on = Media.favs(this).contains(k);
            if (on) Media.favs(this).edit().remove(k).apply();
            else Media.favs(this).edit().putBoolean(k, true).apply();
            fav.setText(on ? "♡" : "♥");
        });
        edit = Media.button(bar, "Edit", v -> startActivity(new Intent(this, EditActivity.class).setData(Media.shown.get(pos).uri())));
        Media.button(bar, "Share", v -> {
            Media m = Media.shown.get(pos);
            Intent i = new Intent(Intent.ACTION_SEND).setType(m.video ? "video/*" : "image/*")
                    .putExtra(Intent.EXTRA_STREAM, m.uri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(i, "Share"));
        });
        Media.button(bar, "▶", v -> move(1));
        root.addView(bar);
        setContentView(root);
        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a != null && Math.abs(b.getX() - a.getX()) > 150 && Math.abs(vx) > Math.abs(vy)) move(vx < 0 ? 1 : -1);
                return false;
            }
        });
        stage.setOnTouchListener((v, e) -> { swipe.onTouchEvent(e); return true; });
        show();
    }

    private void move(int d) {
        int n = pos + d;
        if (n >= 0 && n < Media.shown.size()) { pos = n; show(); }
    }

    private void show() {
        Media m = Media.shown.get(pos);
        video.stopPlayback();
        video.setVisibility(m.video ? View.VISIBLE : View.GONE);
        image.setVisibility(m.video ? View.GONE : View.VISIBLE);
        edit.setEnabled(!m.video);
        fav.setText(Media.favs(this).contains("" + m.id) ? "♥" : "♡");
        if (m.video) { video.setVideoURI(m.uri()); video.start(); }
        else try { image.setImageBitmap(getContentResolver().loadThumbnail(m.uri(), new Size(2048, 2048), null)); }
        catch (Exception e) { image.setImageDrawable(null); }
    }
}
