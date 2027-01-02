package com.my.gallery;
import android.content.*;
import android.net.Uri;
import android.provider.MediaStore;
import android.view.View;
import android.widget.*;
import java.util.*;

class Media {
    final long id; final boolean video;
    String name = "", folder = "", path = ""; long size, created, modified;
    Media(long id, boolean video) { this.id = id; this.video = video; }
    static List<Media> shown = new ArrayList<>();

    android.net.Uri outside;
    Uri uri() {
        if (outside != null) return outside;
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
        b.setTextColor(0xFFECEFF4); b.setTextSize(13); b.setStateListAnimator(null);
        b.setMinWidth(0); b.setMinimumWidth(0); b.setPadding(4, 0, 4, 0);
        android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
        g.setColor(0xFF262B36); g.setCornerRadius(28); g.setStroke(2, 0xFF3D4558);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x557AA2F7), g, null));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.setMargins(6, 6, 6, 6);
        bar.addView(b, p);
        return b;
    }
}
