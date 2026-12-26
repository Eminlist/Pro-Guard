package com.proguard.admin

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.*

/** Self-contained map: downloads OSM tiles, draws device marker, trail and geofence zones. */
class MapView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) : View(ctx, attrs) {
    var centerLat = 40.4093; var centerLng = 49.8671
    var zoom = 15
    var deviceLat: Double? = null; var deviceLng: Double? = null
    var deviceAccuracy: Float = 0f; var deviceBearing: Float = -1f
    var zones: List<Zone> = emptyList()
    var trail: List<Pair<Double, Double>> = emptyList()
    var onLongPress: ((Double, Double) -> Unit)? = null

    data class Zone(val id: String, val name: String, val lat: Double, val lng: Double, val radiusM: Double)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var downX = 0f; private var downY = 0f; private var prevX = 0f; private var prevY = 0f
    private var moved = false; private var downTime = 0L
    private val tileCache = mutableMapOf<Long, Bitmap>()
    private val exec = java.util.concurrent.Executors.newFixedThreadPool(4)

    private fun world(lat: Double, lng: Double, z: Int): DoubleArray {
        val n = 2.0.pow(z)
        val x = (lng + 180.0) / 360.0 * n * 256.0
        val latRad = Math.toRadians(lat)
        val y = (1.0 - ln(tan(latRad) + 1.0 / cos(latRad)) / PI) / 2.0 * n * 256.0
        return doubleArrayOf(x, y)
    }
    private fun latLngFromWorld(x: Double, y: Double, z: Int): DoubleArray {
        val n = 2.0.pow(z)
        val lng = x / (n * 256.0) * 360.0 - 180.0
        val latRad = atan(sinh(PI * (1 - 2 * y / (n * 256.0))))
        return doubleArrayOf(Math.toDegrees(latRad), lng)
    }
    private fun toScreen(lat: Double, lng: Double): FloatArray {
        val c = world(centerLat, centerLng, zoom)
        val p = world(lat, lng, zoom)
        return floatArrayOf((p[0] - c[0] + width / 2.0).toFloat(), (p[1] - c[1] + height / 2.0).toFloat())
    }
    private fun getTile(key: Long, tx: Int, ty: Int): Bitmap? {
        tileCache[key]?.let { return it }
        exec.execute {
            try {
                val conn = (java.net.URL("https://tile.openstreetmap.org/$zoom/$tx/$ty.png").openConnection() as java.net.HttpURLConnection).apply {
                    setRequestProperty("User-Agent", "ProGuard/0.4 (family safety)")
                    connectTimeout = 10000
                }
                val bmp = BitmapFactory.decodeStream(conn.inputStream)
                conn.disconnect()
                if (bmp != null) {
                    synchronized(tileCache) { if (tileCache.size > 300) tileCache.clear(); tileCache[key] = bmp }
                    postInvalidate()
                }
            } catch (_: Exception) {}
        }
        return null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.color = Color.parseColor("#0A0F1A"); paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        val c = world(centerLat, centerLng, zoom)
        val startTx = floor((c[0] - width / 2.0) / 256.0).toInt()
        val endTx = floor((c[0] + width / 2.0) / 256.0).toInt()
        val startTy = floor((c[1] - height / 2.0) / 256.0).toInt()
        val endTy = floor((c[1] + height / 2.0) / 256.0).toInt()
        val maxT = 1 shl zoom
        for (tx in startTx..endTx) for (ty in startTy..endTy) {
            val wtx = ((tx % maxT) + maxT) % maxT
            if (ty < 0 || ty >= maxT) continue
            val key = (zoom.toLong() shl 40) or (wtx.toLong() shl 20) or ty.toLong()
            val b = getTile(key, wtx, ty)
            val left = (tx * 256.0 - c[0] + width / 2.0).toFloat()
            val top = (ty * 256.0 - c[1] + height / 2.0).toFloat()
            if (b != null) canvas.drawBitmap(b, left, top, null)
            else { paint.color = Color.parseColor("#111A2B"); canvas.drawRect(left, top, left + 256, top + 256, paint) }
        }
        if (trail.size > 1) {
            paint.color = Color.parseColor("#35D5E5"); paint.strokeWidth = 5f; paint.style = Paint.Style.STROKE
            val path = Path()
            trail.forEachIndexed { i, p -> val s = toScreen(p.first, p.second); if (i == 0) path.moveTo(s[0], s[1]) else path.lineTo(s[0], s[1]) }
            canvas.drawPath(path, paint); paint.style = Paint.Style.FILL
        }
        val mpp = 156543.03392 * cos(Math.toRadians(centerLat)) / 2.0.pow(zoom)
        for (z in zones) {
            val s = toScreen(z.lat, z.lng)
            var r = if (mpp > 0) (z.radiusM / mpp).toFloat() else 0f
            if (r < 2f) r = 2f
            paint.color = Color.parseColor("#2235D5E5"); paint.style = Paint.Style.FILL
            canvas.drawCircle(s[0], s[1], r, paint)
            paint.color = Color.parseColor("#35D5E5"); paint.style = Paint.Style.STROKE; paint.strokeWidth = 4f
            canvas.drawCircle(s[0], s[1], r, paint); paint.style = Paint.Style.FILL
            paint.color = Color.WHITE; paint.textSize = 30f; paint.textAlign = Paint.Align.CENTER
            canvas.drawText(z.name, s[0], s[1] - r - 12, paint)
        }
        val dLat = deviceLat; val dLng = deviceLng
        if (dLat != null && dLng != null) {
            val s = toScreen(dLat, dLng)
            val r = if (mpp > 0) (deviceAccuracy / mpp).toFloat() else 0f
            if (r > 4 && r < 800) { paint.color = Color.parseColor("#3335D5E5"); canvas.drawCircle(s[0], s[1], r, paint) }
            paint.color = Color.parseColor("#35D5E5"); canvas.drawCircle(s[0], s[1], 26f, paint)
            paint.color = Color.WHITE; canvas.drawCircle(s[0], s[1], 14f, paint)
            paint.color = Color.parseColor("#35D5E5"); canvas.drawCircle(s[0], s[1], 8f, paint)
            if (deviceBearing >= 0) {
                val rad = Math.toRadians(deviceBearing.toDouble())
                paint.strokeWidth = 6f; paint.color = Color.WHITE
                canvas.drawLine(s[0], s[1], s[0] + (sin(rad) * 44).toFloat(), s[1] - (cos(rad) * 44).toFloat(), paint)
                paint.style = Paint.Style.FILL
            }
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.action) {
            MotionEvent.ACTION_DOWN -> { downX = e.x; prevX = e.x; downY = e.y; prevY = e.y; moved = false; downTime = System.currentTimeMillis() }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - prevX; val dy = e.y - prevY
                if (abs(e.x - downX) > 12 || abs(e.y - downY) > 12) moved = true
                if (moved) {
                    val c = world(centerLat, centerLng, zoom)
                    val ll = latLngFromWorld(c[0] - dx, c[1] - dy, zoom)
                    centerLat = ll[0]; centerLng = ll[1]; prevX = e.x; prevY = e.y; invalidate()
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    if (System.currentTimeMillis() - downTime >= 600 && onLongPress != null) {
                        val c = world(centerLat, centerLng, zoom)
                        val ll = latLngFromWorld(c[0] + (e.x - width / 2.0), c[1] + (e.y - height / 2.0), zoom)
                        onLongPress?.invoke(ll[0], ll[1])
                    } else recenter()
                }
            }
        }
        return true
    }
    fun zoomIn() { if (zoom < 19) { zoom++; invalidate() } }
    fun zoomOut() { if (zoom > 3) { zoom--; invalidate() } }
    fun recenter() { deviceLat?.let { centerLat = it }; deviceLng?.let { centerLng = it }; invalidate() }
}
