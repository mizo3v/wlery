package com.my.gallery;
import android.app.Activity;
import android.app.AlertDialog;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.text.InputType;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.ImageDecoder;
import android.net.Uri;
import java.util.ArrayList;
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
    private Button speed;
    private MediaPlayer player;
    private int speedAt = 2, startVolume;
    private float startBright;
    private boolean vertical;
    private static final float[] SPEEDS = {0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f};

    public void onCreate(Bundle s) {
        super.onCreate(s);
        Uri in = getIntent().getData();
        if (Intent.ACTION_VIEW.equals(getIntent().getAction()) && in != null) openOutside(in);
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
        fav = Media.button(bar, "♡", v -> toggle());
        edit = Media.button(bar, "Edit", v -> {
            if (Media.shown.get(pos).video) trimDialog();
            else startActivity(new Intent(this, EditActivity.class).setData(Media.shown.get(pos).uri()));
        });
        Media.button(bar, "🔒", v -> unlock());
        speed = Media.button(bar, "1x", v -> {
            speedAt = (speedAt + 1) % SPEEDS.length;
            applySpeed();
        });
        Media.button(bar, "▶", v -> move(1));
        root.addView(bar);
        setContentView(root);
        swipe = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            public boolean onDown(MotionEvent e) {
                vertical = false;
                startVolume = audio().getStreamVolume(AudioManager.STREAM_MUSIC);
                float now = getWindow().getAttributes().screenBrightness;
                startBright = now < 0 ? 0.5f : now;
                return true;
            }
            public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                if (a == null || video.getVisibility() != View.VISIBLE) return false;
                float up = a.getY() - b.getY();
                if (!vertical && (Math.abs(up) < 40 || Math.abs(up) < Math.abs(b.getX() - a.getX()))) return false;
                vertical = true;
                float part = up / Math.max(1, video.getRootView().getHeight() * 0.6f);
                if (a.getRawX() < getResources().getDisplayMetrics().widthPixels / 2f) {
                    WindowManager.LayoutParams w = getWindow().getAttributes();
                    w.screenBrightness = Math.max(0.01f, Math.min(1f, startBright + part));
                    getWindow().setAttributes(w);
                    hint("Brightness " + Math.round(w.screenBrightness * 100) + "%");
                } else {
                    int max = audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    int v = Math.max(0, Math.min(max, startVolume + Math.round(part * max)));
                    audio().setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
                    hint("Volume " + v * 100 / max + "%");
                }
                return true;
            }
            public boolean onDoubleTap(MotionEvent e) { toggle(); return true; }
            public boolean onSingleTapConfirmed(MotionEvent e) { if (video.getVisibility() == View.VISIBLE) mc.show(); return true; }
            public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                if (a != null && Math.abs(b.getX() - a.getX()) > 150 && Math.abs(vx) > Math.abs(vy)) move(vx < 0 ? 1 : -1);
                return false;
            }
        });
        stage.setOnTouchListener((v, e) -> { swipe.onTouchEvent(e); return true; });
        video.setOnTouchListener((v, e) -> { swipe.onTouchEvent(e); return true; });
        video.setOnPreparedListener(p -> { player = p; applySpeed(); });
        show();
    }

    private Toast toast;
    private void hint(String text) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, text, Toast.LENGTH_SHORT); toast.show();
    }
    private AudioManager audio() { return (AudioManager) getSystemService(AUDIO_SERVICE); }

    private void applySpeed() {
        speed.setText(SPEEDS[speedAt] + "x");
        if (player != null) try { player.setPlaybackParams(player.getPlaybackParams().setSpeed(SPEEDS[speedAt])); }
        catch (Exception e) { hint("This speed is not supported"); }
    }

    private void trimDialog() {
        Media m = Media.shown.get(pos);
        int total = Math.max(0, video.getDuration() / 1000);
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        EditText from = new EditText(this), to = new EditText(this);
        from.setHint("Start (seconds)"); to.setHint("End (seconds)");
        from.setInputType(InputType.TYPE_CLASS_NUMBER); to.setInputType(InputType.TYPE_CLASS_NUMBER);
        from.setText("0"); to.setText("" + total);
        box.addView(from); box.addView(to);
        new AlertDialog.Builder(this).setTitle("Trim video").setView(box).setNegativeButton("Cancel", null)
                .setPositiveButton("Save copy", (d, w) -> {
                    try {
                        long a = Long.parseLong(from.getText().toString()), b = Long.parseLong(to.getText().toString());
                        if (b <= a) { hint("End must be after start"); return; }
                        hint("Saving…");
                        new Thread(() -> {
                            String result = Trim.save(this, m.uri(), a * 1000000, b * 1000000)
                                    ? "Saved in Movies/MyGallery" : "Could not trim this video";
                            runOnUiThread(() -> hint(result));
                        }).start();
                    } catch (NumberFormatException e) { hint("Enter numbers"); }
                }).show();
    }

    private void toggle() {
        Media m = Media.shown.get(pos);
        m.toggleFav(this);
        fav.setText(m.isFav(this) ? "♥" : "♡");
    }

    private void unlock() {
        EditText box = new EditText(this);
        box.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        new AlertDialog.Builder(this).setTitle("Password to share").setView(box)
                .setPositiveButton("Share", (d, w) -> {
                    if (box.getText().toString().equals("wpo")) share();
                    else Toast.makeText(this, "Wrong password", Toast.LENGTH_SHORT).show();
                }).setNegativeButton("Cancel", null).show();
    }

    private void share() {
        Media m = Media.shown.get(pos);
        Intent i = new Intent(Intent.ACTION_SEND).setType(m.video ? "video/*" : "image/*")
                .putExtra(Intent.EXTRA_STREAM, m.uri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(i, "Share"));
    }

    private void openOutside(Uri in) {
        String type = getIntent().getType() != null ? getIntent().getType() : getContentResolver().getType(in);
        Media m = new Media(-1, type != null && type.startsWith("video"));
        m.outside = in;
        m.name = "" + in.getLastPathSegment();
        try (Cursor c = getContentResolver().query(in, new String[]{"_display_name", "_size"}, null, null, null)) {
            if (c != null && c.moveToFirst()) { m.name = "" + c.getString(0); m.size = c.getLong(1); }
        } catch (Exception ignored) { }
        Media.shown = new ArrayList<>();
        Media.shown.add(m);
    }

    private void move(int d) {
        int n = pos + d;
        if (n >= 0 && n < Media.shown.size()) { pos = n; show(); }
    }

    private void show() {
        Media m = Media.shown.get(pos);
        video.stopPlayback(); player = null; speedAt = 2; speed.setText("1x");
        speed.setEnabled(m.video);
        video.setVisibility(m.video ? View.VISIBLE : View.GONE);
        image.setVisibility(m.video ? View.GONE : View.VISIBLE);
        fav.setText(m.isFav(this) ? "♥" : "♡");
        if (m.video) { video.setVideoURI(m.uri()); video.start(); }
        else try { image.setImageBitmap(getContentResolver().loadThumbnail(m.uri(), new Size(2048, 2048), null)); }
        catch (Exception e) {
            try { image.setImageBitmap(ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(), m.uri()),
                    (d, i, s) -> d.setTargetSampleSize(Math.max(1, Math.max(i.getSize().getWidth(), i.getSize().getHeight()) / 2048)))); }
            catch (Exception x) { image.setImageDrawable(null); }
        }
    }
}
