package com.my.gallery;
import android.content.*;
import android.media.*;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.nio.ByteBuffer;

class Trim {
    // Cuts without re-encoding, so the start moves to the nearest earlier key frame.
    static boolean save(Context c, Uri in, long from, long to) {
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put("_display_name", "trim_" + System.currentTimeMillis() + ".mp4");
        v.put("mime_type", "video/mp4");
        v.put("relative_path", "Movies/MyGallery");
        Uri out = r.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
        MediaExtractor x = new MediaExtractor();
        try (ParcelFileDescriptor fd = r.openFileDescriptor(out, "rw")) {
            x.setDataSource(c, in, null);
            MediaMuxer mux = new MediaMuxer(fd.getFileDescriptor(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            try {
                int[] map = new int[x.getTrackCount()];
                int max = 8 << 20;
                for (int i = 0; i < map.length; i++) {
                    MediaFormat f = x.getTrackFormat(i);
                    map[i] = mux.addTrack(f);
                    x.selectTrack(i);
                    if (f.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) max = Math.max(max, f.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE));
                }
                MediaMetadataRetriever meta = new MediaMetadataRetriever();
                meta.setDataSource(c, in);
                String turn = meta.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION);
                meta.release();
                if (turn != null) mux.setOrientationHint(Integer.parseInt(turn));
                mux.start();
                x.seekTo(from, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
                long base = x.getSampleTime();
                ByteBuffer buf = ByteBuffer.allocate(max);
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                while (x.getSampleTrackIndex() >= 0 && x.getSampleTime() <= to) {
                    int size = x.readSampleData(buf, 0);
                    if (size < 0) break;
                    int key = (x.getSampleFlags() & MediaExtractor.SAMPLE_FLAG_SYNC) != 0 ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                    info.set(0, size, Math.max(0, x.getSampleTime() - base), key);
                    mux.writeSampleData(map[x.getSampleTrackIndex()], buf, info);
                    x.advance();
                }
                mux.stop();
            } finally { mux.release(); }
            return true;
        } catch (Exception e) {
            r.delete(out, null, null);
            return false;
        } finally { x.release(); }
    }
}
