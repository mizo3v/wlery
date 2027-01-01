package com.my.gallery;
import android.content.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import java.util.*;

class Media {
    final long id; final boolean video;
    String name = "", folder = ""; long size, created, modified;
    Media(long id, boolean video) { this.id = id; this.video = video; }
    static List<Media> shown = new ArrayList<>();

    Uri uri() {
        return ContentUris.withAppendedId(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id);
    }
    String key() { return name + "|" + size; }
    boolean isFav(Context c) { return favs(c).contains(key()); }
    void toggleFav(Context c) {
        if (isFav(c)) favs(c).edit().remove(key()).apply();
        else favs(c).edit().putBoolean(key(), true).apply();
    }
    static SharedPreferences favs(Context c) { return c.getSharedPreferences("favs", 0); }

    static Button button(LinearLayout bar, String text, View.OnClickListener l) {
        Button b = new Button(bar.getContext());
        b.setText(text); b.setAllCaps(false); b.setOnClickListener(l);
        bar.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
        return b;
    }
}
