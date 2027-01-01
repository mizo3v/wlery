package com.my.gallery;
import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.Formatter;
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
    private int tab = 0, size, sort = 0;
    private static final String[] SORTS = {"Date created", "Date modified", "Size", "Name"};
    private String folder;
    private int folderSort = 0;
    private Runnable pending;
    private long pendingId;
    private final Handler handler = new Handler(Looper.getMainLooper());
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
        grid.setOnItemClickListener((p, v, pos, id) -> tap(pos));
        LinearLayout tools = new LinearLayout(this);
        Media.button(tools, "Folders", v -> chooseFolder());
        Media.button(tools, "Sort", v -> chooseSort());
        root.addView(bar); root.addView(tools); root.addView(info); root.addView(grid);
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
        String type = "media_type";
        try (Cursor c = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[]{"_id", type, "_display_name", "_size", "date_added", "date_modified", "bucket_display_name", "datetaken"},
                type + " IN (1,3)", null, null)) {
            while (c != null && c.moveToNext()) {
                Media m = new Media(c.getLong(0), c.getInt(1) == 3);
                m.name = "" + c.getString(2); m.size = c.getLong(3);
                m.created = c.getLong(7) > 0 ? c.getLong(7) : c.getLong(4) * 1000;
                m.modified = c.getLong(5); m.folder = c.getString(6) == null ? "Other" : c.getString(6);
                if (tab == 1 && m.video || tab == 2 && !m.video) continue;
                if (tab == 3 && !m.isFav(this)) continue;
                if (folder != null && !folder.equals(m.folder)) continue;
                list.add(m);
            }
        }
        Comparator<Media> order = sort == 0 ? Comparator.comparingLong((Media m) -> m.created).reversed()
                : sort == 1 ? Comparator.comparingLong((Media m) -> m.modified).reversed()
                : sort == 2 ? Comparator.comparingLong((Media m) -> m.size).reversed()
                : Comparator.comparing((Media m) -> m.name, String.CASE_INSENSITIVE_ORDER);
        list.sort(order);
        info.setText("v3 · " + (folder == null ? "All folders" : folder) + " · " + list.size() + " items · " + SORTS[sort]);
        adapter.notifyDataSetChanged();
    }

    private void chooseFolder() {
        String keep = folder; int keepTab = tab;
        folder = null; tab = 0; load();
        Map<String, long[]> info = new HashMap<>(); // count, last modified, size
        for (Media m : list) {
            long[] f = info.computeIfAbsent(m.folder, k -> new long[3]);
            f[0]++; f[1] = Math.max(f[1], m.modified); f[2] += m.size;
        }
        folder = keep; tab = keepTab; load();
        List<String> names = new ArrayList<>(info.keySet()), labels = new ArrayList<>();
        names.sort(String.CASE_INSENSITIVE_ORDER);
        if (folderSort == 0) names.sort((x, y) -> Long.compare(info.get(y)[1], info.get(x)[1]));
        if (folderSort == 2) names.sort((x, y) -> Long.compare(info.get(y)[2], info.get(x)[2]));
        labels.add("All folders");
        for (String n : names) labels.add(n + "  (" + info.get(n)[0] + " · " + Formatter.formatShortFileSize(this, info.get(n)[2]) + ")");
        String[] by = {"Last modified", "Name", "Size"};
        new AlertDialog.Builder(this).setTitle("Folders by " + by[folderSort].toLowerCase())
                .setItems(labels.toArray(new String[0]), (d, i) -> { folder = i == 0 ? null : names.get(i - 1); load(); })
                .setNeutralButton("Change order", (d, w) -> { folderSort = (folderSort + 1) % 3; chooseFolder(); })
                .show();
    }

    private void chooseSort() {
        new AlertDialog.Builder(this).setTitle("Sort by").setItems(SORTS, (d, i) -> { sort = i; load(); }).show();
    }

    private void tap(int pos) {
        Media m = list.get(pos);
        if (pending != null && pendingId == m.id) {
            handler.removeCallbacks(pending); pending = null;
            m.toggleFav(this); load();
            return;
        }
        if (pending != null) handler.removeCallbacks(pending);
        List<Media> copy = new ArrayList<>(list);
        pendingId = m.id;
        pending = () -> {
            pending = null;
            Media.shown = copy;
            startActivity(new Intent(this, ViewerActivity.class).putExtra("pos", pos));
        };
        handler.postDelayed(pending, ViewConfiguration.getDoubleTapTimeout());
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
            ((TextView) f.getChildAt(1)).setText((m.video ? " ▶" : "") + (m.isFav(MainActivity.this) ? " ♥" : ""));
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
