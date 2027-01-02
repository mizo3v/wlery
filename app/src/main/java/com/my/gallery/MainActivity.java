package com.my.gallery;
import android.app.Activity;
import android.app.AlertDialog;
import android.text.format.Formatter;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import java.io.*;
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
    private int folderSort = 1;
    private final Set<Long> selected = new HashSet<>();
    private LinearLayout actions;
    private TextView count;
    private List<Media> waiting;
    private String target;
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
        for (int i = 0; i < names.length; i++) { final int t = i; Media.button(bar, names[i], v -> { tab = t; selected.clear(); load(); refreshBar(); }); }
        info = new TextView(this); info.setPadding(16, 8, 16, 8);
        grid = new GridView(this);
        size = getResources().getDisplayMetrics().widthPixels / 3;
        grid.setNumColumns(3); grid.setAdapter(adapter);
        grid.setOnItemClickListener((p, v, pos, id) -> tap(pos));
        LinearLayout tools = new LinearLayout(this);
        Media.button(tools, "Folders", v -> chooseFolder());
        Media.button(tools, "Sort", v -> chooseSort());
        Media.button(tools, "Import ♥", v -> importFavs());
        grid.setOnItemLongClickListener((p, v, pos, id) -> {
            if (pending != null) { handler.removeCallbacks(pending); pending = null; }
            toggleSelect(list.get(pos));
            return true;
        });
        actions = new LinearLayout(this); actions.setOrientation(LinearLayout.VERTICAL);
        count = new TextView(this); count.setPadding(16, 8, 16, 0);
        LinearLayout row = new LinearLayout(this);
        Media.button(row, "All", v -> { for (Media m : list) selected.add(m.id); refreshBar(); });
        Media.button(row, "♥", v -> {
            for (Media m : picked()) if (!m.isFav(this)) m.toggleFav(this);
            selected.clear(); load(); refreshBar();
        });
        Media.button(row, "Copy", v -> chooseTarget(false));
        Media.button(row, "Move", v -> chooseTarget(true));
        Media.button(row, "Delete", v -> delete());
        Media.button(row, "Cancel", v -> { selected.clear(); refreshBar(); });
        actions.addView(count); actions.addView(row); actions.setVisibility(View.GONE);
        root.addView(bar); root.addView(tools); root.addView(info);
        root.addView(grid, new LinearLayout.LayoutParams(-1, 0, 1));
        root.addView(actions);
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
                new String[]{"_id", type, "_display_name", "_size", "date_added", "date_modified", "bucket_display_name", "datetaken", "relative_path"},
                type + " IN (1,3)", null, null)) {
            while (c != null && c.moveToNext()) {
                Media m = new Media(c.getLong(0), c.getInt(1) == 3);
                m.name = "" + c.getString(2); m.size = c.getLong(3);
                m.created = c.getLong(7) > 0 ? c.getLong(7) : c.getLong(4) * 1000;
                m.modified = c.getLong(5); m.path = "" + c.getString(8); m.folder = c.getString(6) == null ? "Other" : c.getString(6);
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
        info.setText("v6 · " + (folder == null ? "All folders" : folder) + " · " + list.size() + " items · " + SORTS[sort]);
        adapter.notifyDataSetChanged();
    }

    private void chooseFolder() {
        String keep = folder; int keepTab = tab;
        folder = null; tab = 0; load();
        Map<String, long[]> info = new HashMap<>(); // count, modified, created, size
        for (Media m : list) {
            long[] f = info.computeIfAbsent(m.folder, k -> new long[4]);
            f[0]++; f[1] = Math.max(f[1], m.modified); f[2] = Math.max(f[2], m.created); f[3] += m.size;
        }
        folder = keep; tab = keepTab; load();
        List<String> names = new ArrayList<>(info.keySet()), shownNames = new ArrayList<>();
        ArrayAdapter<String> rows = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, new ArrayList<>());
        Runnable fill = () -> {
            names.sort(String.CASE_INSENSITIVE_ORDER);
            int col = folderSort == 0 ? 3 : folderSort == 1 ? 1 : 2;
            if (folderSort != 3) names.sort((x, y) -> Long.compare(info.get(y)[col], info.get(x)[col]));
            rows.clear();
            rows.add("All folders");
            for (String n : names) rows.add(n + "  (" + info.get(n)[0] + " · " + Formatter.formatShortFileSize(this, info.get(n)[3]) + ")");
        };
        Spinner drop = new Spinner(this);
        drop.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Sort by: Size", "Sort by: Last modified", "Sort by: Created", "Sort by: Name"}));
        drop.setSelection(folderSort);
        drop.setPadding(24, 24, 24, 24);
        fill.run();
        drop.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> p, View v, int i, long id) { folderSort = i; fill.run(); }
            public void onNothingSelected(AdapterView<?> p) { }
        });
        new AlertDialog.Builder(this).setCustomTitle(drop)
                .setAdapter(rows, (d, i) -> { folder = i == 0 ? null : names.get(i - 1); selected.clear(); load(); })
                .show();
    }

    private void importFavs() {
        String keep = folder; int keepTab = tab;
        folder = null; tab = 0; load();
        Set<Long> ids = new HashSet<>();
        try (Cursor c = getContentResolver().query(MediaStore.Files.getContentUri("external"),
                new String[]{"_id"}, "is_favorite = 1", null, null)) {
            while (c != null && c.moveToNext()) ids.add(c.getLong(0));
        }
        int found = 0;
        for (Media m : list) if (ids.contains(m.id)) { found++; if (!m.isFav(this)) m.toggleFav(this); }
        folder = keep; tab = keepTab; load();
        say(found == 0 ? "No shared favorites found" : found + " favorite(s) imported");
    }

    private List<Media> picked() {
        List<Media> out = new ArrayList<>();
        for (Media m : list) if (selected.contains(m.id)) out.add(m);
        return out;
    }

    private void refreshBar() {
        actions.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        count.setText(picked().size() + " selected");
        adapter.notifyDataSetChanged();
    }

    private void toggleSelect(Media m) {
        if (!selected.remove(m.id)) selected.add(m.id);
        refreshBar();
    }

    private List<Uri> uris(List<Media> items) {
        List<Uri> u = new ArrayList<>();
        for (Media m : items) u.add(m.uri());
        return u;
    }

    private void delete() {
        if (picked().isEmpty()) return;
        ask(MediaStore.createDeleteRequest(getContentResolver(), uris(picked())), 2);
    }

    private void ask(PendingIntent request, int code) {
        try { startIntentSenderForResult(request.getIntentSender(), code, null, 0, 0, 0); }
        catch (Exception e) { say("Not possible: " + e.getMessage()); }
    }

    private void say(String text) { Toast.makeText(this, text, Toast.LENGTH_LONG).show(); }

    private void chooseTarget(boolean move) {
        List<Media> items = picked();
        if (items.isEmpty()) return;
        TreeSet<String> paths = new TreeSet<>();
        String keep = folder; int keepTab = tab;
        folder = null; tab = 0; load();
        for (Media m : list) if (m.path.startsWith("DCIM/") || m.path.startsWith("Pictures/")) paths.add(m.path);
        folder = keep; tab = keepTab; load();
        List<String> all = new ArrayList<>(paths);
        all.add(0, "+ New folder");
        new AlertDialog.Builder(this).setTitle(move ? "Move to" : "Copy to")
                .setItems(all.toArray(new String[0]), (d, i) -> {
                    if (i > 0) { start(items, all.get(i), move); return; }
                    EditText box = new EditText(this);
                    box.setHint("Folder name");
                    new AlertDialog.Builder(this).setTitle("New folder in Pictures").setView(box)
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("OK", (x, w) -> {
                                String n = box.getText().toString().replaceAll("[/\\\\:*?\"<>|]", "").trim();
                                if (n.isEmpty() || n.startsWith(".")) say("Invalid folder name");
                                else start(items, "Pictures/" + n + "/", move);
                            }).show();
                }).show();
    }

    private void start(List<Media> items, String path, boolean move) {
        waiting = items; target = path;
        if (move) ask(MediaStore.createWriteRequest(getContentResolver(), uris(items)), 3);
        else transfer(false);
    }

    protected void onActivityResult(int code, int result, Intent data) {
        if (result != RESULT_OK) return;
        if (code == 2) { selected.clear(); load(); refreshBar(); }
        if (code == 3 && waiting != null) transfer(true);
    }

    private void transfer(boolean move) {
        List<Media> items = waiting; String path = target;
        say(move ? "Moving…" : "Copying…");
        new Thread(() -> {
            int failed = 0;
            for (Media m : items) if (!(move ? moveOne(m, path) : copyOne(m, path))) failed++;
            int bad = failed;
            runOnUiThread(() -> {
                say(bad == 0 ? "Done" : bad + " file(s) failed");
                selected.clear(); load(); refreshBar();
            });
        }).start();
    }

    private boolean moveOne(Media m, String path) {
        try {
            ContentValues v = new ContentValues();
            v.put("relative_path", path);
            return getContentResolver().update(m.uri(), v, null, null) > 0;
        } catch (Exception e) { return false; }
    }

    private boolean copyOne(Media m, String path) {
        Uri out = null;
        try {
            ContentValues v = new ContentValues();
            v.put("_display_name", m.name);
            v.put("mime_type", getContentResolver().getType(m.uri()));
            v.put("relative_path", path);
            out = getContentResolver().insert(m.video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
            try (InputStream in = getContentResolver().openInputStream(m.uri());
                 OutputStream o = getContentResolver().openOutputStream(out)) {
                byte[] buf = new byte[1 << 16];
                for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            }
            return true;
        } catch (Exception e) {
            if (out != null) getContentResolver().delete(out, null, null);
            return false;
        }
    }

    public void onBackPressed() {
        if (selected.isEmpty()) super.onBackPressed();
        else { selected.clear(); refreshBar(); }
    }

    private void chooseSort() {
        new AlertDialog.Builder(this).setTitle("Sort by").setItems(SORTS, (d, i) -> { sort = i; load(); }).show();
    }

    private void tap(int pos) {
        Media m = list.get(pos);
        if (!selected.isEmpty()) { toggleSelect(m); return; }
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
            ((TextView) f.getChildAt(1)).setText((m.video ? " ▶" : "") + (m.isFav(MainActivity.this) ? " ♥" : "") + (selected.contains(m.id) ? " ✅" : ""));
            String key = "" + m.id;
            iv.setAlpha(selected.contains(m.id) ? 0.4f : 1f);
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
