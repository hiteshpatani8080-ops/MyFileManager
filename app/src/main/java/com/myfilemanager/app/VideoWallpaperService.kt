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
        private var isPrepared = false
        private var isPreparing = false
        private var currentPath: String? = null

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            if (holder.surface?.isValid == true) {
                attachOrStart(holder)
            }
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            if (holder.surface?.isValid != true) return
            val mp = mediaPlayer
            if (mp == null && !isPreparing) {
                attachOrStart(holder)
            } else if (mp != null && isPrepared) {
                try {
                    mp.setSurface(holder.surface)
                    if (isVisible && !mp.isPlaying) mp.start()
                } catch (_: Exception) {
                    startOrReloadVideo(holder)
                }
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            val holder = surfaceHolder
            if (visible) {
                val savedPath = getSavedPath()
                val mp = mediaPlayer
                if (savedPath.isNullOrBlank()) {
                    releasePlayer()
                    return
                }
                if (mp != null && currentPath == savedPath && holder.surface?.isValid == true) {
                    try {
                        mp.setSurface(holder.surface)
                        if (isPrepared && !mp.isPlaying) {
                            mp.start()
                        }
                        return
                    } catch (_: Exception) {
                        startOrReloadVideo(holder)
                        return
                    }
                }
                if (!isPreparing) {
                    attachOrStart(holder)
                }
            } else {
                try {
                    mediaPlayer?.let { mp ->
                        if (isPrepared && mp.isPlaying) mp.pause()
                    }
                } catch (_: Exception) {
                }
            }
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            super.onSurfaceDestroyed(holder)
            try {
                mediaPlayer?.pause()
                mediaPlayer?.setSurface(null)
            } catch (_: Exception) {
            }
        }

        override fun onDestroy() {
            super.onDestroy()
            releasePlayer()
        }

        private fun getSavedPath(): String? =
            getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE)
                .getString("video_wallpaper_path", null)

        private fun attachOrStart(holder: SurfaceHolder) {
            val path = getSavedPath()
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
            if (existing != null && currentPath == path && isPrepared) {
                try {
                    if (holder.surface?.isValid == true) {
                        existing.setSurface(holder.surface)
                    }
                    if (isVisible && !existing.isPlaying) {
                        existing.start()
                    }
                    return
                } catch (_: Exception) {
                    releasePlayer()
                }
            }

            if (!isPreparing) {
                startOrReloadVideo(holder)
            }
        }

        private fun startOrReloadVideo(holder: SurfaceHolder) {
            val path = getSavedPath()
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
            isPreparing = true

            try {
                val mp = MediaPlayer().apply {
                    if (holder.surface?.isValid == true) {
                        setSurface(holder.surface)
                    }
                    setDataSource(file.absolutePath)
                    setVolume(0f, 0f)
                    isLooping = true
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                        setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    }
                    setOnPreparedListener { player ->
                        isPreparing = false
                        isPrepared = true
                        val valid = surfaceHolder.surface?.isValid == true
                        if (valid && isVisible) {
                            try {
                                player.setSurface(surfaceHolder.surface)
                                player.start()
                            } catch (_: Exception) {
                            }
                        } else {
                            try {
                                if (player.isPlaying) player.pause()
                            } catch (_: Exception) {
                            }
                        }
                    }
                    setOnErrorListener { _, _, _ ->
                        isPreparing = false
                        releasePlayer()
                        true
                    }
                    prepareAsync()
                }
                mediaPlayer = mp
            } catch (_: Exception) {
                isPreparing = false
                releasePlayer()
            }
        }

        private fun releasePlayer() {
            isPrepared = false
            isPreparing = false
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
