package com.proguard.admin;

import android.content.Context;
import android.graphics.*;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

/** Self-contained map: downloads OSM tiles, draws device marker, trail and geofences. */
public class MapView extends View {
    private double centerLat = 40.4093, centerLng = 49.8671;
    private int zoom = 15;
    private JSONObject device;
    private JSONArray history;
    private JSONArray zones;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tilePaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private float downX, downY, lastX, lastY;
    private boolean moved = false;
    private static final int TILE_CACHE_MAX = 256;
    // Access-order LRU: ən köhnə kafel çıxarılır (hamısını birdən silmir → zoom/pan donmur).
    private final java.util.LinkedHashMap<Long, Bitmap> tileCache =
            new java.util.LinkedHashMap<Long, Bitmap>(16, 0.75f, true) {
                @Override protected boolean removeEldestEntry(java.util.Map.Entry<Long, Bitmap> eldest) {
                    return size() > TILE_CACHE_MAX;
                }
            };
    private final java.util.concurrent.ExecutorService exec = java.util.concurrent.Executors.newFixedThreadPool(4);
    private final java.util.Set<Long> inflight = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<Long, Boolean>());
    public interface OnZonePickListener { void onZonePicked(double lat, double lng); }
    private OnZonePickListener zonePickListener;
    private long downTime = 0;

    public MapView(Context c) { super(c); }
    public MapView(Context c, AttributeSet a) { super(c, a); }

    public void setOnZonePickListener(OnZonePickListener l) { this.zonePickListener = l; }

    public void setZones(JSONArray z) { this.zones = z; invalidate(); }

    public double[] getCenter() { return new double[]{centerLat, centerLng}; }

    public void setDevice(JSONObject d, JSONArray h) { updateDevice(d, h, true); }

    public void updateDevice(JSONObject d, JSONArray h, boolean moveCamera) {
        this.device = d; this.history = h;
        if (d != null) this.zones = d.optJSONArray("zones");
        if (moveCamera && d != null && d.has("lat") && !d.isNull("lat")) {
            centerLat = d.optDouble("lat"); centerLng = d.optDouble("lng");
        }
        invalidate();
    }

    private double[] world(double lat, double lng, int z) {
        double n = Math.pow(2, z);
        double x = (lng + 180.0) / 360.0 * n * 256.0;
        double latRad = Math.toRadians(lat);
        double y = (1.0 - Math.log(Math.tan(latRad) + 1.0 / Math.cos(latRad)) / Math.PI) / 2.0 * n * 256.0;
        return new double[]{x, y};
    }

    private double[] latLngFromWorld(double x, double y, int z) {
        double n = Math.pow(2, z);
        double lng = x / (n * 256.0) * 360.0 - 180.0;
        double latRad = Math.atan(Math.sinh(Math.PI * (1 - 2 * y / (n * 256.0))));
        return new double[]{Math.toDegrees(latRad), lng};
    }

    private float[] toScreen(double lat, double lng) {
        double[] c = world(centerLat, centerLng, zoom);
        double[] p = world(lat, lng, zoom);
        return new float[]{(float) (p[0] - c[0] + getWidth() / 2.0), (float) (p[1] - c[1] + getHeight() / 2.0)};
    }

    private Bitmap cachedTile(long key) {
        synchronized (tileCache) { return tileCache.get(key); }
    }

    private Bitmap getTile(long key, int tx, int ty) {
        Bitmap b = cachedTile(key);
        if (b != null) return b;
        if (!inflight.add(key)) return null;
        final int z = zoom;
        exec.execute(() -> {
            try {
                BitmapFactory.Options opt = new BitmapFactory.Options();
                opt.inPreferredConfig = Bitmap.Config.RGB_565; // yarıya qədər az yaddaş, daha az donma
<<<<<<< HEAD
                java.io.File dir = new java.io.File(getContext().getCacheDir(), "tiles-osm");
=======
                java.io.File dir = new java.io.File(getContext().getCacheDir(), "tiles");
>>>>>>> origin/main
                if (!dir.exists()) dir.mkdirs();
                java.io.File f = new java.io.File(dir, z + "_" + tx + "_" + ty + ".png");
                Bitmap bmp = null;
                if (f.exists() && f.length() > 80) bmp = BitmapFactory.decodeFile(f.getAbsolutePath(), opt);
                if (bmp == null) {
                    java.net.HttpURLConnection conn = (java.net.HttpURLConnection)
                            new java.net.URL("https://tile.openstreetmap.org/" + z + "/" + tx + "/" + ty + ".png").openConnection();
                    conn.setRequestProperty("User-Agent", "ProGuard-Android (+https://github.com/Eminlist/Pro-Guard)");
                    conn.setConnectTimeout(4000);
                    conn.setReadTimeout(4000);
                    java.io.InputStream in = conn.getInputStream();
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                    in.close();
                    conn.disconnect();
                    byte[] raw = bos.toByteArray();
                    bmp = BitmapFactory.decodeByteArray(raw, 0, raw.length, opt);
                    if (bmp != null) {
                        java.io.FileOutputStream fos = new java.io.FileOutputStream(f);
                        fos.write(raw);
                        fos.close();
                    }
                }
                if (bmp != null) {
                    synchronized (tileCache) {
                        tileCache.put(key, bmp); // LRU özü köhnəni çıxarır, hamısını silmir
                    }
                    postInvalidate();
                }
            } catch (Exception ignored) {
            } finally {
                inflight.remove(key);
            }
        });
        return null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        paint.setColor(Color.parseColor("#0A0F1A"));
        canvas.drawRect(0, 0, getWidth(), getHeight(), paint);

        double[] c = world(centerLat, centerLng, zoom);
        int startTx = (int) Math.floor((c[0] - getWidth() / 2.0) / 256.0);
        int endTx = (int) Math.floor((c[0] + getWidth() / 2.0) / 256.0);
        int startTy = (int) Math.floor((c[1] - getHeight() / 2.0) / 256.0);
        int endTy = (int) Math.floor((c[1] + getHeight() / 2.0) / 256.0);
        int maxT = 1 << zoom;
        for (int tx = startTx; tx <= endTx; tx++) {
            for (int ty = startTy; ty <= endTy; ty++) {
                int wtx = ((tx % maxT) + maxT) % maxT;
                if (ty < 0 || ty >= maxT) continue;
                long key = ((long) zoom << 40) | ((long) wtx << 20) | ty;
                Bitmap b = getTile(key, wtx, ty);
                float left = (float) (tx * 256.0 - c[0] + getWidth() / 2.0);
                float top = (float) (ty * 256.0 - c[1] + getHeight() / 2.0);
                if (b != null) {
                    canvas.drawBitmap(b, left, top, null);
                    continue;
                }
                // Kafel hələ gəlməyib: üst zoom-dakı kafeli böyüdüb göster (qara ekran olmasın).
                boolean drawn = false;
                for (int d = 1; d <= 2 && !drawn; d++) {
                    int az = zoom - d;
                    if (az < 0) break;
                    int span = 1 << d;
                    int amax = 1 << az;
                    int atx = ((wtx >> d) % amax + amax) % amax;
                    int aty = ty >> d;
                    if (aty < 0 || aty >= amax) continue;
                    long akey = ((long) az << 40) | ((long) atx << 20) | aty;
                    Bitmap ab = cachedTile(akey);
                    if (ab != null && !ab.isRecycled()) {
                        int sub = 256 / span;
                        int sx = (wtx & (span - 1)) * sub;
                        int sy = (ty & (span - 1)) * sub;
                        Rect src = new Rect(sx, sy, sx + sub, sy + sub);
                        RectF dst = new RectF(left, top, left + 256, top + 256);
                        canvas.drawBitmap(ab, src, dst, tilePaint);
                        drawn = true;
                    }
                }
                if (!drawn) {
                    paint.setColor(Color.parseColor("#111A2B"));
                    canvas.drawRect(left, top, left + 256, top + 256, paint);
                }
            }
        }

        if (history != null && history.length() > 1) {
            paint.setColor(Color.parseColor("#00C2FF"));
            paint.setStrokeWidth(5);
            paint.setStyle(Paint.Style.STROKE);
            Path path = new Path();
            for (int i = 0; i < history.length(); i++) {
                JSONObject p = history.optJSONObject(i);
                if (p == null) continue;
                float[] s = toScreen(p.optDouble("lat"), p.optDouble("lng"));
                if (i == 0) path.moveTo(s[0], s[1]); else path.lineTo(s[0], s[1]);
            }
            canvas.drawPath(path, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        if (zones != null) {
            double mpp = 156543.03392 * Math.cos(Math.toRadians(centerLat)) / Math.pow(2, zoom);
            for (int i = 0; i < zones.length(); i++) {
                JSONObject z = zones.optJSONObject(i);
                if (z == null) continue;
                float[] s = toScreen(z.optDouble("lat"), z.optDouble("lng"));
                float r = mpp > 0 ? (float) (z.optDouble("radius_m", 150) / mpp) : 0;
                if (r < 2) r = 2;
                paint.setColor(Color.parseColor("#2200C2FF"));
                canvas.drawCircle(s[0], s[1], r, paint);
                paint.setColor(Color.parseColor("#00C2FF"));
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(4);
                canvas.drawCircle(s[0], s[1], r, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(Color.WHITE);
                paint.setTextSize(30);
                paint.setTextAlign(Paint.Align.CENTER);
                canvas.drawText(z.optString("name", "Zona"), s[0], s[1] - r - 12, paint);
            }
        }

        if (device != null && device.has("lat") && !device.isNull("lat")) {
            float[] s = toScreen(device.optDouble("lat"), device.optDouble("lng"));
            float accM = (float) device.optDouble("accuracy", 0);
            double mpp = 156543.03392 * Math.cos(Math.toRadians(centerLat)) / Math.pow(2, zoom);
            float r = mpp > 0 ? (float) (accM / mpp) : 0;
            if (r > 4 && r < 800) {
                paint.setColor(Color.parseColor("#3300C2FF"));
                canvas.drawCircle(s[0], s[1], r, paint);
            }
            paint.setColor(Color.parseColor("#00C2FF"));
            canvas.drawCircle(s[0], s[1], 26, paint);
            paint.setColor(Color.WHITE);
            canvas.drawCircle(s[0], s[1], 14, paint);
            paint.setColor(Color.parseColor("#00C2FF"));
            canvas.drawCircle(s[0], s[1], 8, paint);
            float brg = (float) device.optDouble("bearing", -1);
            if (brg >= 0) {
                double rad = Math.toRadians(brg);
                float ax = s[0] + (float) (Math.sin(rad) * 44);
                float ay = s[1] - (float) (Math.cos(rad) * 44);
                paint.setStrokeWidth(6);
                paint.setColor(Color.WHITE);
                canvas.drawLine(s[0], s[1], ax, ay, paint);
            }
            paint.setStyle(Paint.Style.FILL);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                downX = lastX = e.getX(); downY = lastY = e.getY(); moved = false;
                downTime = System.currentTimeMillis();
                break;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getX() - lastX, dy = e.getY() - lastY;
                if (Math.abs(e.getX() - downX) > 12 || Math.abs(e.getY() - downY) > 12) moved = true;
                if (moved) {
                    double[] c = world(centerLat, centerLng, zoom);
                    double[] ll = latLngFromWorld(c[0] - dx, c[1] - dy, zoom);
                    centerLat = ll[0]; centerLng = ll[1];
                    lastX = e.getX(); lastY = e.getY();
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                if (!moved) {
                    long held = System.currentTimeMillis() - downTime;
                    if (held >= 600 && zonePickListener != null) {
                        double[] c = world(centerLat, centerLng, zoom);
                        double[] ll = latLngFromWorld(c[0] + (e.getX() - getWidth() / 2.0),
                                                      c[1] + (e.getY() - getHeight() / 2.0), zoom);
                        zonePickListener.onZonePicked(ll[0], ll[1]);
                    } else if (device != null && device.has("lat") && !device.isNull("lat")) {
                        centerLat = device.optDouble("lat"); centerLng = device.optDouble("lng");
                        invalidate();
                    }
                }
                break;
        }
        return true;
    }

    public void zoomIn() { if (zoom < 19) { zoom++; invalidate(); } }
    public void zoomOut() { if (zoom > 3) { zoom--; invalidate(); } }
    public void recenter() {
        if (device != null && device.has("lat") && !device.isNull("lat")) {
            centerLat = device.optDouble("lat"); centerLng = device.optDouble("lng");
            invalidate();
        }
    }
}
