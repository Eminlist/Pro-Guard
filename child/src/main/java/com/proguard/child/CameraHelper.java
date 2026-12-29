package com.proguard.child;

import android.content.Context;
import android.graphics.ImageFormat;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.media.Image;
import android.media.ImageReader;
import android.os.Handler;
import android.os.HandlerThread;
import android.util.Size;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Kamera2 ilə görünən preview olmadan şəkil çəkir (ön/arxa).
 * Yalnız CAMERA icazəsi veriləndə və paylaşım açıq olanda çağırılır.
 */
public final class CameraHelper {

    public interface Callback {
        void onPhoto(byte[] jpeg);
        void onError(String message);
    }

    public interface VideoCallback {
        void onVideo(byte[] mp4);
        void onError(String message);
    }

    private CameraHelper() {}

    public static void capture(Context ctx, boolean front, Callback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> doCapture(app, front, cb), "proguard-camera").start();
    }

    /** Qısa video klip çəkir (default 10 saniyə). */
    public static void captureVideo(Context ctx, boolean front, int seconds, VideoCallback cb) {
        captureVideo(ctx, front, seconds, false, cb);
    }

    public static void captureVideo(Context ctx, boolean front, int seconds, boolean compact, VideoCallback cb) {
        final Context app = ctx.getApplicationContext();
        new Thread(() -> doCaptureVideo(app, front, seconds, compact, cb), "proguard-video").start();
    }

    private static void doCaptureVideo(Context ctx, boolean front, int seconds, boolean compact, VideoCallback cb) {
        if (seconds < 3) seconds = 3;
        if (seconds > 60) seconds = 60;
        HandlerThread thread = new HandlerThread("proguard-video-thread");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        final byte[][] holder = new byte[1][];
        final String[] errorHolder = new String[1];
        final CountDownLatch latch = new CountDownLatch(1);
        android.media.MediaRecorder recorder = null;
        CameraDevice camera = null;
        SurfaceTexture dummyTexture = null;
        Surface dummySurface = null;
        java.io.File tmpFile = null;
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) { cb.onError("Kamera xidməti yoxdur"); thread.quitSafely(); return; }
            String chosenId = null;
            int wantFacing = front ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
            Size best = null;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != wantFacing) continue;
                android.hardware.camera2.params.StreamConfigurationMap map =
                        cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map == null) continue;
                Size[] sizes = map.getOutputSizes(android.graphics.SurfaceTexture.class);
                if (sizes == null || sizes.length == 0) continue;
                Size localBest = sizes[0];
                long localArea = (long) localBest.getWidth() * localBest.getHeight();
                long bestScore = Long.MAX_VALUE;
                for (Size s : sizes) {
                    long area = (long) s.getWidth() * s.getHeight();
                    if (!compact) {
                        if (area > localArea && area <= 1920L * 1080L) { localBest = s; localArea = area; }
                    } else if (area <= 854L * 480L) {
                        long score = Math.abs(area - 640L * 480L);
                        if (score < bestScore) { localBest = s; bestScore = score; }
                    }
                }
                chosenId = id;
                best = localBest;
                break;
            }
            if (chosenId == null || best == null) {
                cb.onError(front ? "Ön kamera tapılmadı" : "Arxa kamera tapılmadı");
                thread.quitSafely();
                return;
            }
            tmpFile = java.io.File.createTempFile("proguard_video_", ".mp4", ctx.getCacheDir());
            final java.io.File outFile = tmpFile;
            recorder = new android.media.MediaRecorder();
            recorder.setAudioSource(android.media.MediaRecorder.AudioSource.MIC);
            recorder.setVideoSource(android.media.MediaRecorder.VideoSource.SURFACE);
            recorder.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4);
            recorder.setOutputFile(outFile.getAbsolutePath());
            recorder.setVideoEncodingBitRate(compact ? 450000 : 1500000);
            recorder.setVideoFrameRate(24);
            recorder.setVideoSize(best.getWidth(), best.getHeight());
            recorder.setVideoEncoder(android.media.MediaRecorder.VideoEncoder.H264);
            recorder.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(16000);
            recorder.setAudioEncodingBitRate(compact ? 32000 : 64000);
            recorder.prepare();
            final android.media.MediaRecorder finalRecorder = recorder;
            dummyTexture = new SurfaceTexture(1);
            dummyTexture.setDefaultBufferSize(1, 1);
            dummySurface = new Surface(dummyTexture);
            final Surface finalDummy = dummySurface;
            final Surface recSurface = recorder.getSurface();
            final int secs = seconds;
            cm.openCamera(chosenId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice cam) {
                    try {
                        cam.createCaptureSession(Arrays.asList(recSurface, finalDummy),
                                new CameraCaptureSession.StateCallback() {
                                    @Override public void onConfigured(CameraCaptureSession session) {
                                        try {
                                            CaptureRequest.Builder b = cam.createCaptureRequest(CameraDevice.TEMPLATE_RECORD);
                                            b.addTarget(recSurface);
                                            b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                                            session.setRepeatingRequest(b.build(), null, handler);
                                            finalRecorder.start();
                                            handler.postDelayed(() -> {
                                                try { finalRecorder.stop(); } catch (Exception ignored) {}
                                                latch.countDown();
                                            }, secs * 1000L);
                                        } catch (Exception e) {
                                            errorHolder[0] = e.getMessage();
                                            latch.countDown();
                                        }
                                    }
                                    @Override public void onConfigureFailed(CameraCaptureSession session) {
                                        errorHolder[0] = "Video sessiyası qurula bilmədi";
                                        latch.countDown();
                                    }
                                }, handler);
                    } catch (Exception e) {
                        errorHolder[0] = e.getMessage();
                        latch.countDown();
                    }
                }
                @Override public void onDisconnected(CameraDevice cam) { cam.close(); latch.countDown(); }
                @Override public void onError(CameraDevice cam, int error) {
                    cam.close();
                    errorHolder[0] = "Kamera xətası: " + error;
                    latch.countDown();
                }
            }, handler);
            boolean ok = latch.await(secs + 20L, TimeUnit.SECONDS);
            if (!ok) errorHolder[0] = "Video çəkilmə vaxtı keçdi";
            if (outFile.exists() && outFile.length() > 0) {
                try (java.io.FileInputStream fis = new java.io.FileInputStream(outFile)) {
                    holder[0] = fis.readAllBytes();
                }
            }
        } catch (Exception e) {
            errorHolder[0] = e.getMessage();
        } finally {
            try { if (recorder != null) { try { recorder.reset(); } catch (Exception ignored) {} recorder.release(); } } catch (Exception ignored) {}
            try { if (camera != null) camera.close(); } catch (Exception ignored) {}
            try { if (dummySurface != null) dummySurface.release(); } catch (Exception ignored) {}
            try { if (dummyTexture != null) dummyTexture.release(); } catch (Exception ignored) {}
            try { if (tmpFile != null && tmpFile.exists()) tmpFile.delete(); } catch (Exception ignored) {}
            thread.quitSafely();
        }
        if (holder[0] != null && holder[0].length > 0) cb.onVideo(holder[0]);
        else cb.onError(errorHolder[0] == null ? "Video çəkilə bilmədi" : errorHolder[0]);
    }

    private static void doCapture(Context ctx, boolean front, Callback cb) {
        HandlerThread thread = new HandlerThread("proguard-cam-thread");
        thread.start();
        Handler handler = new Handler(thread.getLooper());
        final byte[][] holder = new byte[1][];
        final String[] errorHolder = new String[1];
        final CountDownLatch latch = new CountDownLatch(1);
        final CameraDevice[] cameraHolder = new CameraDevice[1];
        ImageReader reader = null;
        CameraDevice camera = null;
        SurfaceTexture dummyTexture = null;
        Surface dummySurface = null;
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm == null) { cb.onError("Kamera xidməti yoxdur"); thread.quitSafely(); return; }
            String chosenId = null;
            Size best = null;
            int wantFacing = front ? CameraCharacteristics.LENS_FACING_FRONT : CameraCharacteristics.LENS_FACING_BACK;
            for (String id : cm.getCameraIdList()) {
                CameraCharacteristics cc = cm.getCameraCharacteristics(id);
                Integer facing = cc.get(CameraCharacteristics.LENS_FACING);
                if (facing == null || facing != wantFacing) continue;
                android.hardware.camera2.params.StreamConfigurationMap map =
                        cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
                if (map == null) continue;
                Size[] sizes = map.getOutputSizes(ImageFormat.JPEG);
                if (sizes == null || sizes.length == 0) continue;
                Size localBest = sizes[0];
                long localArea = (long) localBest.getWidth() * localBest.getHeight();
                for (Size s : sizes) {
                    long area = (long) s.getWidth() * s.getHeight();
                    if (area > localArea && area <= 8000000L) { localBest = s; localArea = area; }
                }
                chosenId = id;
                best = localBest;
                break;
            }
            if (chosenId == null || best == null) {
                cb.onError(front ? "Ön kamera tapılmadı" : "Arxa kamera tapılmadı");
                thread.quitSafely();
                return;
            }
            final String cameraId = chosenId;
            final Size captureSize = best;
            reader = ImageReader.newInstance(captureSize.getWidth(), captureSize.getHeight(), ImageFormat.JPEG, 1);
            final ImageReader finalReader = reader;
            finalReader.setOnImageAvailableListener(r -> {
                Image img = null;
                try {
                    img = r.acquireLatestImage();
                    if (img != null) {
                        ByteBuffer buf = img.getPlanes()[0].getBuffer();
                        byte[] bytes = new byte[buf.remaining()];
                        buf.get(bytes);
                        holder[0] = bytes;
                    }
                } catch (Exception e) {
                    errorHolder[0] = e.getMessage();
                } finally {
                    if (img != null) img.close();
                    latch.countDown();
                }
            }, handler);

            dummyTexture = new SurfaceTexture(1);
            dummyTexture.setDefaultBufferSize(1, 1);
            dummySurface = new Surface(dummyTexture);
            final Surface finalDummy = dummySurface;

            cm.openCamera(cameraId, new CameraDevice.StateCallback() {
                @Override public void onOpened(CameraDevice cam) {
                    cameraHolder[0] = cam;
                    try {
                        cam.createCaptureSession(Arrays.asList(finalReader.getSurface(), finalDummy),
                                new CameraCaptureSession.StateCallback() {
                                    @Override public void onConfigured(CameraCaptureSession session) {
                                        try {
                                            CaptureRequest.Builder b = cam.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
                                            b.addTarget(finalReader.getSurface());
                                            b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO);
                                            b.set(CaptureRequest.JPEG_ORIENTATION, 0);
                                            session.capture(b.build(), null, handler);
                                        } catch (Exception e) {
                                            errorHolder[0] = e.getMessage();
                                            latch.countDown();
                                        }
                                    }
                                    @Override public void onConfigureFailed(CameraCaptureSession session) {
                                        errorHolder[0] = "Kamera sessiyası qurula bilmədi";
                                        latch.countDown();
                                    }
                                }, handler);
                    } catch (Exception e) {
                        errorHolder[0] = e.getMessage();
                        latch.countDown();
                    }
                }
                @Override public void onDisconnected(CameraDevice cam) { cam.close(); latch.countDown(); }
                @Override public void onError(CameraDevice cam, int error) {
                    cam.close();
                    errorHolder[0] = "Kamera xətası: " + error;
                    latch.countDown();
                }
            }, handler);

            boolean ok = latch.await(20, TimeUnit.SECONDS);
            if (!ok && holder[0] == null) errorHolder[0] = "Şəkil çəkilmə vaxti keçdi";
        } catch (Exception e) {
            errorHolder[0] = e.getMessage();
        } finally {
            try { if (cameraHolder[0] != null) cameraHolder[0].close(); } catch (Exception ignored) {}
            try { if (camera != null) camera.close(); } catch (Exception ignored) {}
            try { if (reader != null) reader.close(); } catch (Exception ignored) {}
            try { if (dummySurface != null) dummySurface.release(); } catch (Exception ignored) {}
            try { if (dummyTexture != null) dummyTexture.release(); } catch (Exception ignored) {}
            thread.quitSafely();
        }
        if (holder[0] != null) cb.onPhoto(holder[0]);
        else cb.onError(errorHolder[0] == null ? "Şəkil çəkilə bilmədi" : errorHolder[0]);
    }
}
