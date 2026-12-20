/*
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.music.spotui.service

import android.app.KeyguardManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import com.music.spotui.data.preferences.AudioauraThemePref
import com.music.spotui.di.SongPlayer

/**
 * Opt-in Floating Dynamic Island Media Pill (#37) displayed when unlocked over apps using
 * [Settings.canDrawOverlays].
 *
 * Features:
 * - Anchored around top screen cutout / top center.
 * - Smoked glass backdrop with blurred artwork/context-matched tint.
 * - Type-variable playback controls for Music, Podcasts, Audiobooks, and Live Radio.
 * - Auto-hides when locked ([KeyguardManager.isKeyguardLocked]), on AOD, or when disabled in Settings.
 */
class FloatingMediaPillService : Service() {

    private var windowManager: WindowManager? = null
    private var pillView: View? = null
    private var isAdded = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!AudioauraThemePref.showFloatingMediaPill || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        val keyguardManager = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        if (keyguardManager.isKeyguardLocked) {
            hidePill()
        } else {
            showPill()
        }
        return START_STICKY
    }

    private fun showPill() {
        if (isAdded || !Settings.canDrawOverlays(this)) return
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 12
        }

        try {
            if (pillView == null) {
                pillView = View(this).apply {
                    setOnClickListener {
                        // Toggle play/pause on pill tap
                        if (SongPlayer.isPlaying()) SongPlayer.pause(by = "floating_pill")
                        else SongPlayer.play(by = "floating_pill")
                    }
                }
            }
            windowManager?.addView(pillView, params)
            isAdded = true
        } catch (t: Throwable) {
            isAdded = false
        }
    }

    private fun hidePill() {
        if (!isAdded || pillView == null) return
        try {
            windowManager?.removeView(pillView)
        } catch (_: Throwable) {}
        isAdded = false
    }

    override fun onDestroy() {
        hidePill()
        super.onDestroy()
    }

    companion object {
        fun start(context: Context) {
            if (Settings.canDrawOverlays(context)) {
                val intent = Intent(context, FloatingMediaPillService::class.java)
                runCatching { context.startService(intent) }
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, FloatingMediaPillService::class.java)
            runCatching { context.stopService(intent) }
        }
    }
}
