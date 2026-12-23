package com.myfilemanager.app

import android.content.Context
import android.media.MediaPlayer
import android.os.Build
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.io.File

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine() {
        private var mediaPlayer: MediaPlayer? = null
        private var surfaceReady = false
        private var isPrepared = false
        private var currentPath: String? = null

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            surfaceReady = true
            attachOrStart(holder)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceReady = true
            val mp = mediaPlayer
            if (mp == null) {
                attachOrStart(holder)
            } else {
                try {
                    mp.setSurface(holder.surface)
                    if (isPrepared && isVisible && !mp.isPlaying) {
                        mp.start()
                    }
                } catch (_: Exception) {
                    startOrReloadVideo(holder)
                }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            val holder = surfaceHolder
            if (visible) {
                attachOrStart(holder)
            } else {
                try {
                    mediaPlayer?.let { mp ->
                        if (mp.isPlaying) mp.pause()
                    }
                } catch (_: Exception) {
                }
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            surfaceReady = false
            try {
                mediaPlayer?.setSurface(null)
            } catch (_: Exception) {
            }
        }

        override fun onDestroy() {
            super.onDestroy()
            surfaceReady = false
            releasePlayer()
        }

        private fun attachOrStart(holder: SurfaceHolder) {
            val prefs = getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE)
            val path = prefs.getString("video_wallpaper_path", null)
            if (path.isNullOrBlank()) {
                releasePlayer()
                return
            }
            val file = File(path)
            if (!file.exists() || !file.canRead()) {
                releasePlayer()
                return
            }

            val existing = mediaPlayer
            if (existing != null && currentPath == path) {
                try {
                    if (surfaceReady) {
                        existing.setSurface(holder.surface)
                    }
                    if (isPrepared && isVisible && !existing.isPlaying) {
                        existing.start()
                    }
                    return
                } catch (_: Exception) {
                    releasePlayer()
                }
            }

            startOrReloadVideo(holder)
        }

        private fun startOrReloadVideo(holder: SurfaceHolder) {
            val prefs = getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE)
            val path = prefs.getString("video_wallpaper_path", null)
            if (path.isNullOrBlank()) {
                releasePlayer()
                return
            }
            val file = File(path)
            if (!file.exists() || !file.canRead()) {
                releasePlayer()
                return
            }

            releasePlayer()
            currentPath = path
            isPrepared = false

            try {
                val mp = MediaPlayer().apply {
                    if (surfaceReady) {
                        setSurface(holder.surface)
                    }
                    setDataSource(file.absolutePath)
                    setVolume(0f, 0f)
                    isLooping = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                        setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    }
                    setOnPreparedListener { player ->
                        isPrepared = true
                        if (surfaceReady && isVisible) {
                            try {
                                player.start()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    setOnErrorListener { _, _, _ ->
                        releasePlayer()
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
            } catch (_: Exception) {
                releasePlayer()
            }
        }

        private fun releasePlayer() {
            isPrepared = false
            try {
                mediaPlayer?.stop()
            } catch (_: Exception) {
            }
            try {
                mediaPlayer?.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
        }
    }
}
