package com.my.gallery;
import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.os.*;
import android.provider.MediaStore;
import android.util.*;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;

public class MainActivity extends Activity {
    private final List<Media> list = new ArrayList<>();
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 8)) {
        protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private int tab = 0, size;
    private GridView grid;
    private TextView info;

    public void onCreate(Bundle s) {
        super.onCreate(s);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        LinearLayout bar = new LinearLayout(this);
        String[] names = {"All", "Photos", "Videos", "♥ Favs"};
        for (int i = 0; i < names.length; i++) { final int t = i; Media.button(bar, names[i], v -> { tab = t; load(); }); }
        info = new TextView(this); info.setPadding(16, 8, 16, 8);
        grid = new GridView(this);
        size = getResources().getDisplayMetrics().widthPixels / 3;
        grid.setNumColumns(3); grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> {
            Media.shown = new ArrayList<>(list);
            startActivity(new Intent(this, ViewerActivity.class).putExtra("pos", pos));
        });
        root.addView(bar); root.addView(info); root.addView(grid);
        setContentView(root);
        String[] perms = Build.VERSION.SDK_INT >= 33
                ? new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"}
                : new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
        requestPermissions(perms, 1);
    }

    protected void onResume() { super.onResume(); load(); }
    public void onRequestPermissionsResult(int r, String[] p, int[] g) { load(); }

    private void load() {
        list.clear();
        String type = MediaStore.Files.FileColumns.MEDIA_TYPE;
        try (Cursor c = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[]{"_id", type}, type + " IN (1,3)", null, "date_added DESC")) {
            while (c != null && c.moveToNext()) {
                Media m = new Media(c.getLong(0), c.getInt(1) == 3);
                if (tab == 1 && m.video || tab == 2 && !m.video) continue;
                if (tab == 3 && !Media.favs(this).contains("" + m.id)) continue;
                list.add(m);
            }
        }
        info.setText(list.isEmpty() ? "Nothing here. Check the app's photo permission." : list.size() + " items");
        adapter.notifyDataSetChanged();
    }

    private final BaseAdapter adapter = new BaseAdapter() {
        public int getCount() { return list.size(); }
        public Object getItem(int i) { return list.get(i); }
        public long getItemId(int i) { return list.get(i).id; }
        public View getView(int i, View old, ViewGroup parent) {
            FrameLayout f = (FrameLayout) old;
            if (f == null) {
                f = new FrameLayout(MainActivity.this);
                f.setLayoutParams(new AbsListView.LayoutParams(-1, size));
                f.setPadding(2, 2, 2, 2);
                ImageView iv = new ImageView(MainActivity.this); iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                f.addView(iv, -1, -1);
                f.addView(new TextView(MainActivity.this), -2, -2);
            }
            Media m = list.get(i);
            ImageView iv = (ImageView) f.getChildAt(0);
            ((TextView) f.getChildAt(1)).setText((m.video ? " ▶" : "") + (Media.favs(MainActivity.this).contains("" + m.id) ? " ♥" : ""));
            String key = "" + m.id;
            iv.setTag(key); iv.setImageBitmap(cache.get(key));
            if (cache.get(key) == null) pool.execute(() -> {
                try {
                    Bitmap b = getContentResolver().loadThumbnail(m.uri(), new Size(size, size), null);
                    cache.put(key, b);
                    iv.post(() -> { if (key.equals(iv.getTag())) iv.setImageBitmap(b); });
                } catch (Exception ignored) { }
            });
            return f;
        }
    };
}
