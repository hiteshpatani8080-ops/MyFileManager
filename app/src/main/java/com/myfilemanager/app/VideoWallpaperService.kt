package com.myfilemanager.app

import android.content.Context
import android.media.MediaPlayer
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import java.io.File

class VideoWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = VideoEngine()

    private inner class VideoEngine : Engine() {
        private var mediaPlayer: MediaPlayer? = null
        private var surfaceReady = false
        private var currentPath: String? = null

        override fun onSurfaceCreated(holder: SurfaceHolder) {
            super.onSurfaceCreated(holder)
            surfaceReady = true
            startOrReloadVideo(holder)
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            super.onSurfaceChanged(holder, format, width, height)
            surfaceReady = true
            if (mediaPlayer == null) {
                startOrReloadVideo(holder)
            }
        }

        override fun onVisibilityChanged(visible: Boolean) {
            super.onVisibilityChanged(visible)
            val holder = surfaceHolder
            if (visible) {
                val prefs = getSharedPreferences("my_fm_prefs", Context.MODE_PRIVATE)
                val savedPath = prefs.getString("video_wallpaper_path", null)
                if (savedPath != currentPath) {
                    startOrReloadVideo(holder)
                } else {
                    val mp = mediaPlayer
                    if (mp != null) {
                        try {
                            if (!mp.isPlaying) mp.start()
                        } catch (_: Exception) {
                            startOrReloadVideo(holder)
                        }
                    } else if (surfaceReady) {
                        startOrReloadVideo(holder)
                    }
                }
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
            releasePlayer()
        }

        override fun onDestroy() {
            super.onDestroy()
            surfaceReady = false
            releasePlayer()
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

            try {
                val mp = MediaPlayer().apply {
                    setSurface(holder.surface)
                    setDataSource(file.absolutePath)
                    setVolume(0f, 0f)
                    isLooping = true
                    setOnPreparedListener { player ->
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
