package com.example.videodl

import android.app.Application
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL

class App : Application() {

    override fun onCreate() {
        super.onCreate()
        // Pehli baar init mein thoda time lagta hai (python + yt-dlp unpack hota hai),
        // isliye background thread par.
        Thread {
            try {
                YoutubeDL.getInstance().init(this)
                FFmpeg.getInstance().init(this)
                ready = true
            } catch (e: Exception) {
                initError = e.message ?: e.toString()
            }
        }.start()
    }

    companion object {
        @Volatile
        var ready: Boolean = false

        @Volatile
        var initError: String? = null
    }
}
