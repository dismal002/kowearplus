package com.dismal.kowearplus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import java.io.IOException;

final class BadgeBackdrop extends FrameLayout {
    private long gifStarted;
    private final BadgeMedia media;
    private boolean playbackRequested;
    private MediaPlayer player;
    private boolean playing;
    private boolean prepared;
    private boolean seeking;
    private boolean startedVideo;
    private final StillView still;
    private TextureView texture;
    private boolean videoFailed;

    BadgeBackdrop(Context context, BadgeMedia badgeMedia) {
        super(context);
        this.media = badgeMedia;
        setImportantForAccessibility(4);
        StillView stillView = new StillView(context);
        this.still = stillView;
        addView(stillView, new FrameLayout.LayoutParams(-1, -1));
    }

    void setPlaying(boolean playing) {
        this.playbackRequested = playing;
        updatePlayback();
    }

    private void updatePlayback() {
        boolean shouldPlay = this.playbackRequested && isAttachedToWindow() && isShown() && getWindowVisibility() == 0;
        boolean changed = this.playing != shouldPlay;
        this.playing = shouldPlay;
        if (changed && this.media.gif != null) {
            this.gifStarted = SystemClock.uptimeMillis();
            this.still.setLayerType(shouldPlay ? LAYER_TYPE_SOFTWARE : LAYER_TYPE_NONE, null);
            this.still.invalidate();
        }
        if (this.media.video) {
            if (!isAttachedToWindow() || !isShown() || getWindowVisibility() != 0) {
                stopVideo();
                return;
            }
            if (!changed || !shouldPlay || this.videoFailed) {
                if (changed && !shouldPlay) {
                    pauseVideo();
                    return;
                }
                return;
            }
            TextureView textureView = this.texture;
            if (textureView == null) {
                startVideo();
            } else if (this.player == null && textureView.isAvailable()) {
                prepareVideo(this.texture.getSurfaceTexture());
            } else {
                resumeVideo();
            }
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updatePlayback();
    }

    @Override
    protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updatePlayback();
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        updatePlayback();
    }

    @Override
    protected void onDetachedFromWindow() {
        setPlaying(false);
        stopVideo();
        super.onDetachedFromWindow();
    }

    private void startVideo() {
        if (this.texture != null) {
            return;
        }
        TextureView textureView = new TextureView(getContext());
        this.texture = textureView;
        textureView.setOpaque(true);
        this.texture.setAlpha(0.0f);
        this.texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture surfaceTexture) {
            }

            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture surfaceTexture, int width, int height) {
                BadgeBackdrop.this.cropVideo(width, height);
                BadgeBackdrop.this.prepareVideo(surfaceTexture);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture surfaceTexture, int width, int height) {
                BadgeBackdrop.this.cropVideo(width, height);
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture surfaceTexture) {
                BadgeBackdrop.this.releasePlayer();
                return true;
            }
        });
        addView(this.texture, new FrameLayout.LayoutParams(-1, -1));
    }


    public void prepareVideo(SurfaceTexture surfaceTexture) {
        if (this.playing && this.player == null) {
            MediaPlayer mediaPlayer = new MediaPlayer();
            this.player = mediaPlayer;
            try {
                mediaPlayer.setDataSource(this.media.file.getPath());
                Surface surface = new Surface(surfaceTexture);
                try {
                    mediaPlayer.setSurface(surface);
                    surface.release();
                    mediaPlayer.setLooping(true);
                    mediaPlayer.setVolume(0.0f, 0.0f);
                    mediaPlayer.setOnPreparedListener(new MediaPlayer.OnPreparedListener() {
                        @Override // android.media.MediaPlayer.OnPreparedListener
                        public final void onPrepared(MediaPlayer preparedPlayer) {
                            BadgeBackdrop.this.onVideoPrepared(preparedPlayer);
                        }
                    });
                    mediaPlayer.setOnSeekCompleteListener(new MediaPlayer.OnSeekCompleteListener() {
                        @Override
                        public final void onSeekComplete(MediaPlayer seekedPlayer) {
                            BadgeBackdrop.this.onVideoSeekComplete(seekedPlayer);
                        }
                    });
                    mediaPlayer.setOnInfoListener(new MediaPlayer.OnInfoListener() {
                        @Override
                        public final boolean onInfo(MediaPlayer infoPlayer, int what, int extra) {
                            return BadgeBackdrop.this.onVideoInfo(infoPlayer, what, extra);
                        }
                    });
                    mediaPlayer.setOnErrorListener(new MediaPlayer.OnErrorListener() {
                        @Override
                        public final boolean onError(MediaPlayer errorPlayer, int what, int extra) {
                            return BadgeBackdrop.this.onVideoError(errorPlayer, what, extra);
                        }
                    });
                    mediaPlayer.prepareAsync();
                } catch (Throwable failure) {
                    surface.release();
                    throw failure;
                }
            } catch (IOException | RuntimeException unused) {
                videoError();
            }
        }
    }

    /* synthetic */ void onVideoPrepared(MediaPlayer mediaPlayer) {
        if (mediaPlayer != this.player) {
            return;
        }
        this.prepared = true;
        try {
            if (this.media.videoPositionMs > 0) {
                this.seeking = true;
                int sdkInt = Build.VERSION.SDK_INT;
                BadgeMedia media = this.media;
                if (sdkInt >= 26) {
                    mediaPlayer.seekTo(media.videoPositionMs, 3);
                    return;
                } else {
                    mediaPlayer.seekTo(media.videoPositionMs);
                    return;
                }
            }
            resumeVideo();
        } catch (IllegalStateException unused) {
            videoError();
        }
    }

    /* synthetic */ void onVideoSeekComplete(MediaPlayer mediaPlayer) {
        if (mediaPlayer != this.player) {
            return;
        }
        this.seeking = false;
        resumeVideo();
    }


    /* synthetic */ boolean onVideoInfo(MediaPlayer mediaPlayer, int what, int extra) {
        TextureView textureView;
        if (mediaPlayer != this.player || (textureView = this.texture) == null || what != MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
            return false;
        }
        textureView.setAlpha(1.0f);
        this.still.setVisibility(4);
        return false;
    }

    /* synthetic */ boolean onVideoError(MediaPlayer mediaPlayer, int what, int extra) {
        if (mediaPlayer != this.player) {
            return true;
        }
        videoError();
        return true;
    }

    private void resumeVideo() {
        MediaPlayer mediaPlayer;
        if (!this.playing || !this.prepared || this.seeking || (mediaPlayer = this.player) == null || this.videoFailed) {
            return;
        }
        try {
            mediaPlayer.start();
            this.startedVideo = true;
        } catch (IllegalStateException unused) {
            videoError();
        }
    }

    private void pauseVideo() {
        MediaPlayer mediaPlayer;
        if (!this.startedVideo || (mediaPlayer = this.player) == null) {
            return;
        }
        try {
            mediaPlayer.pause();
            this.media.videoPositionMs = this.player.getCurrentPosition();
        } catch (IllegalStateException unused) {
        }
        this.startedVideo = false;
    }


    public void cropVideo(int width, int height) {
        if (this.texture == null || width == 0 || height == 0) {
            return;
        }
        float widthPx = width;
        float heightPx = height;
        float scale = Math.max(widthPx / this.media.videoWidth, heightPx / this.media.videoHeight);
        Matrix matrix = new Matrix();
        matrix.setScale((this.media.videoWidth * scale) / widthPx, (this.media.videoHeight * scale) / heightPx, widthPx / 2.0f, heightPx / 2.0f);
        this.texture.setTransform(matrix);
    }

    private void videoError() {
        this.videoFailed = true;
        post(new Runnable() {
            @Override
            public final void run() {
                BadgeBackdrop.this.stopVideo();
            }
        });
    }


    public void stopVideo() {
        releasePlayer();
        TextureView textureView = this.texture;
        if (textureView != null) {
            removeView(textureView);
            this.texture = null;
        }
        this.still.setVisibility(0);
    }

    public void releasePlayer() {
        if (this.player == null) {
            return;
        }
        pauseVideo();
        this.prepared = false;
        this.seeking = false;
        MediaPlayer mediaPlayer = this.player;
        this.player = null;
        mediaPlayer.release();
    }

    private final class StillView extends View {
        private final RectF dest;
        private final Paint paint;

        StillView(Context context) {
            super(context);
            this.paint = new Paint(3);
            this.dest = new RectF();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            boolean showingGif = BadgeBackdrop.this.playing && BadgeBackdrop.this.media.gif != null && BadgeBackdrop.this.media.gif.duration() > 0;
            BadgeMedia media = BadgeBackdrop.this.media;
            int sourceWidth = showingGif ? media.gif.width() : media.poster.getWidth();
            int sourceHeight = showingGif ? media.gif.height() : media.poster.getHeight();
            if (sourceWidth <= 0 || sourceHeight <= 0) {
                return;
            }
            float widthPx = sourceWidth;
            float heightPx = sourceHeight;
            float scale = Math.max(getWidth() / widthPx, getHeight() / heightPx);
            float scaledWidth = widthPx * scale;
            float left = (getWidth() - scaledWidth) / 2.0f;
            float scaledHeight = heightPx * scale;
            float top = (getHeight() - scaledHeight) / 2.0f;
            if (showingGif) {
                int frameTimeMs = (int) ((SystemClock.uptimeMillis() - BadgeBackdrop.this.gifStarted) % ((long) BadgeBackdrop.this.media.gif.duration()));
                int saveCount = canvas.save();
                canvas.translate(left, top);
                canvas.scale(scale, scale);
                BadgeBackdrop.this.media.gif.setTime(frameTimeMs);
                BadgeBackdrop.this.media.gif.draw(canvas, 0.0f, 0.0f, this.paint);
                canvas.restoreToCount(saveCount);
                postInvalidateDelayed(33L);
                return;
            }
            this.dest.set(left, top, scaledWidth + left, scaledHeight + top);
            canvas.drawBitmap(BadgeBackdrop.this.media.poster, (Rect) null, this.dest, this.paint);
        }
    }
}
