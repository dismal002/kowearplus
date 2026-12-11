package com.dismal.kowearplus;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.graphics.Movie;
import android.media.ExifInterface;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.util.Locale;

final class BadgeMedia {
    private static final long MAX_BYTES = 67108864;
    private static final long MAX_GIF_BYTES = 12582912;
    private static final int MAX_STILL_SIDE = 960;
    private static final int MAX_VIDEO_BIT_RATE = 1500000;
    private static final long MAX_VIDEO_BYTES = 16777216;
    private static final int MAX_VIDEO_FPS = 24;
    private static final int MAX_VIDEO_SIDE = 480;
    final File file;
    final Movie gif;
    final Bitmap poster;
    final boolean video;
    final int videoHeight;
    int videoPositionMs;
    final int videoWidth;

    interface ImportStatus {
        void checking();
    }

    static final class VideoNeedsCompression extends IOException {
        VideoNeedsCompression() {
            super("Video exceeds the badge playback profile");
        }
    }

    private BadgeMedia(File file, Bitmap posterBitmap, Movie gifMovie, boolean isVideo, int width, int height) {
        this.file = file;
        this.poster = posterBitmap;
        this.gif = gifMovie;
        this.video = isVideo;
        this.videoWidth = width;
        this.videoHeight = height;
    }

    static BadgeMedia importDocument(Context context, Uri uri, ImportStatus importStatus) throws IOException {
        String mimeType = context.getContentResolver().getType(uri);
        String normalizedType = mimeType == null ? "" : mimeType.toLowerCase(Locale.ROOT);
        boolean isVideo = normalizedType.startsWith("video/");
        long maxBytes = normalizedType.startsWith("image/") ? MAX_BYTES : MAX_VIDEO_BYTES;
        File tempFile = File.createTempFile("badge-", ".part", context.getFilesDir());
        File renamedFile = null;
        try {
            AssetFileDescriptor assetDescriptor = context.getContentResolver().openAssetFileDescriptor(uri, "r");
            try {
                if (assetDescriptor == null) {
                    throw new IOException("No document stream");
                }
                if (assetDescriptor.getLength() > maxBytes) {
                    throw oversizedImport(isVideo);
                }
                FileInputStream inputStream = assetDescriptor.createInputStream();
                try {
                    FileOutputStream outputStream = new FileOutputStream(tempFile);
                    try {
                        byte[] buffer = new byte[32768];
                        long totalBytes = 0;
                        while (true) {
                            checkCancelled();
                            int bytesRead = inputStream.read(buffer, 0, (int) Math.min(32768L, (maxBytes - totalBytes) + 1));
                            if (bytesRead < 0) {
                                break;
                            }
                            totalBytes += (long) bytesRead;
                            if (totalBytes > maxBytes) {
                                throw oversizedImport(isVideo);
                            }
                            outputStream.write(buffer, 0, bytesRead);
                        }
                    } finally {
                        outputStream.close();
                    }
                } finally {
                    inputStream.close();
                }
            } finally {
                if (assetDescriptor != null) {
                    assetDescriptor.close();
                }
            }
            checkCancelled();
            importStatus.checking();
            String baseName = tempFile.getName().substring(0, tempFile.getName().length() - 5);
            File targetFile = new File(tempFile.getParentFile(), baseName + (isVideo ? ".video" : ".media"));
            renamedFile = targetFile;
            if (!tempFile.renameTo(targetFile)) {
                throw new IOException("Unable to save badge media");
            }
            BadgeMedia loadedMedia = load(targetFile, false);
            checkCancelled();
            tempFile.delete();
            return loadedMedia;
        } catch (IOException | RuntimeException failure) {
            tempFile.delete();
            if (renamedFile != null) {
                renamedFile.delete();
            }
            throw failure;
        }
    }

    private static IOException oversizedImport(boolean isVideo) {
        return isVideo ? new VideoNeedsCompression() : new IOException("Document too large");
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedIOException();
        }
    }

    static BadgeMedia openSaved(Context context, String fileName) throws IOException {
        return load(savedFile(context, fileName), false);
    }

    static Bitmap openPoster(Context context, String fileName) throws IOException {
        return load(savedFile(context, fileName), true).poster;
    }

    private static File savedFile(Context context, String fileName) throws IOException {
        if (!BadgeCatalog.validName(fileName)) {
            throw new IOException("Invalid document name");
        }
        return new File(context.getFilesDir(), fileName);
    }

    private static BadgeMedia load(File mediaFile, boolean posterOnly) throws IOException {
        if (!mediaFile.isFile() || mediaFile.length() == 0 || mediaFile.length() > MAX_BYTES) {
            throw new IOException("Invalid document");
        }
        if (mediaFile.getName().endsWith(".video")) {
            return readVideo(mediaFile, posterOnly);
        }
        BitmapFactory.Options boundsOptions = new BitmapFactory.Options();
        boundsOptions.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(mediaFile.getPath(), boundsOptions);
        if (boundsOptions.outWidth <= 0 || boundsOptions.outHeight <= 0) {
            return readVideo(mediaFile, posterOnly);
        }
        boolean isGif = "image/gif".equals(boundsOptions.outMimeType);
        if (isGif && (mediaFile.length() > MAX_GIF_BYTES || boundsOptions.outWidth > 2048 || boundsOptions.outHeight > 2048 || ((long) boundsOptions.outWidth) * ((long) boundsOptions.outHeight) > 2100000)) {
            throw new IOException("GIF too large");
        }
        BitmapFactory.Options decodeOptions = new BitmapFactory.Options();
        decodeOptions.inSampleSize = 1;
        int longestSide = Math.max(boundsOptions.outWidth, boundsOptions.outHeight);
        while (true) {
            if (longestSide / decodeOptions.inSampleSize <= (posterOnly ? 320 : MAX_STILL_SIDE)) {
                break;
            }
            decodeOptions.inSampleSize *= 2;
        }
        Bitmap decodedBitmap = BitmapFactory.decodeFile(mediaFile.getPath(), decodeOptions);
        if (decodedBitmap == null) {
            throw new IOException("Unsupported image");
        }
        Movie decodedGif = (!isGif || posterOnly) ? null : Movie.decodeFile(mediaFile.getPath());
        if (isGif && !posterOnly && decodedGif == null) {
            throw new IOException("Unsupported GIF");
        }
        if ("image/jpeg".equals(boundsOptions.outMimeType)) {
            decodedBitmap = orientJpeg(mediaFile, decodedBitmap);
        }
        Bitmap posterBitmap = decodedBitmap;
        if (decodedGif != null) {
            decodedGif.setTime(0);
        }
        return new BadgeMedia(mediaFile, posterBitmap, decodedGif, false, 0, 0);
    }

    private static void checkVideoTrack(File videoFile) throws IOException {
        if (videoFile.length() > MAX_VIDEO_BYTES) {
            throw new VideoNeedsCompression();
        }
        MediaExtractor mediaExtractor = new MediaExtractor();
        try {
            try {
                mediaExtractor.setDataSource(videoFile.getAbsolutePath());
                for (int trackIndex = 0; trackIndex < mediaExtractor.getTrackCount(); trackIndex++) {
                    MediaFormat trackFormat = mediaExtractor.getTrackFormat(trackIndex);
                    String mimeType = trackFormat.getString("mime");
                    if (mimeType != null && mimeType.startsWith("video/")) {
                        if (!"video/avc".equals(mimeType) || trackFormat.getInteger("width") > MAX_VIDEO_SIDE || trackFormat.getInteger("height") > MAX_VIDEO_SIDE || (trackFormat.containsKey("frame-rate") && trackFormat.getInteger("frame-rate") > MAX_VIDEO_FPS)) {
                            throw new VideoNeedsCompression();
                        }
                        mediaExtractor.release();
                        return;
                    }
                }
                throw new IOException("No video track");
            } catch (RuntimeException error) {
                throw new IOException("Unsupported video", error);
            }
        } catch (Throwable failure) {
            mediaExtractor.release();
            throw failure;
        }
    }

    private static BadgeMedia readVideo(File videoFile, boolean posterOnly) throws IOException {
        int width;
        int height;
        Bitmap frame;
        Bitmap posterBitmap;
        checkVideoTrack(videoFile);
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            try {
                retriever.setDataSource(videoFile.getPath());
                int sourceWidth = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                int sourceHeight = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                int rotationDegrees = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION));
                int bitRate = number(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE));
                if (sourceWidth <= 0 || sourceHeight <= 0) {
                    throw new IOException("No video dimensions");
                }
                int maxSide = MAX_VIDEO_SIDE;
                if (sourceWidth > MAX_VIDEO_SIDE || sourceHeight > MAX_VIDEO_SIDE || bitRate > MAX_VIDEO_BIT_RATE) {
                    throw new VideoNeedsCompression();
                }
                if (rotationDegrees == 90 || rotationDegrees == 270) {
                    width = sourceWidth;
                    height = sourceHeight;
                } else {
                    height = sourceWidth;
                    width = sourceHeight;
                }
                checkCancelled();
                if (Build.VERSION.SDK_INT >= 27) {
                    float scale = Math.min(1.0f, (posterOnly ? 320.0f : 480.0f) / Math.max(height, width));
                    frame = retriever.getScaledFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, Math.max(1, Math.round(height * scale)), Math.max(1, Math.round(width * scale)));
                    if (frame == null) {
                        frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    }
                } else {
                    frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                }
                if (frame == null) {
                    throw new IOException("Video cannot be decoded");
                }
                int longestSide = Math.max(frame.getWidth(), frame.getHeight());
                if (posterOnly) {
                    maxSide = 320;
                }
                if (longestSide > maxSide) {
                    float resizeScale = maxSide / longestSide;
                    Bitmap scaledFrame = Bitmap.createScaledBitmap(frame, Math.max(1, Math.round(frame.getWidth() * resizeScale)), Math.max(1, Math.round(frame.getHeight() * resizeScale)), true);
                    if (scaledFrame != frame) {
                        frame.recycle();
                    }
                    posterBitmap = scaledFrame;
                } else {
                    posterBitmap = frame;
                }
                BadgeMedia result = new BadgeMedia(videoFile, posterBitmap, null, true, height, width);
                retriever.release();
                return result;
            } catch (RuntimeException error) {
                throw new IOException("Unsupported video", error);
            }
        } catch (Throwable failure) {
            retriever.release();
            throw failure;
        }
    }

    private static int number(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException unused) {
            return 0;
        }
    }

    private static Bitmap orientJpeg(File imageFile, Bitmap sourceBitmap) throws IOException {
        int orientation = new ExifInterface(imageFile.getPath()).getAttributeInt("Orientation", 1);
        Matrix matrix = new Matrix();
        switch (orientation) {
            case 2:
                matrix.setScale(-1.0f, 1.0f);
                break;
            case 3:
                matrix.setRotate(180.0f);
                break;
            case 4:
                matrix.setScale(1.0f, -1.0f);
                break;
            case 5:
                matrix.setRotate(90.0f);
                matrix.postScale(-1.0f, 1.0f);
                break;
            case 6:
                matrix.setRotate(90.0f);
                break;
            case 7:
                matrix.setRotate(-90.0f);
                matrix.postScale(-1.0f, 1.0f);
                break;
            case 8:
                matrix.setRotate(-90.0f);
                break;
            default:
                return sourceBitmap;
        }
        Bitmap orientedBitmap = Bitmap.createBitmap(sourceBitmap, 0, 0, sourceBitmap.getWidth(), sourceBitmap.getHeight(), matrix, true);
        if (orientedBitmap != sourceBitmap) {
            sourceBitmap.recycle();
        }
        return orientedBitmap;
    }
}
