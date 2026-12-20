package com.club.livescore

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.*
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.SurfaceHolder
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pedro.common.ConnectChecker
import com.pedro.encoder.input.gl.render.filters.`object`.ImageObjectFilterRender
import com.pedro.encoder.utils.gl.TranslateTo
import com.pedro.library.rtmp.RtmpCamera2
import com.pedro.library.view.OpenGlView

class MainActivity : AppCompatActivity(), ConnectChecker, SurfaceHolder.Callback {

    private lateinit var glView: OpenGlView
    private lateinit var cam: RtmpCamera2
    private val filter = ImageObjectFilterRender()
    private val ui = Handler(Looper.getMainLooper())

    private var homeGoals = 0
    private var awayGoals = 0
    private var seconds = 0
    private var timerOn = false
    private var filterReady = false

    private val tick = object : Runnable {
        override fun run() {
            if (timerOn) { seconds++; refreshScoreboard() }
            ui.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        askPermissions()

        glView = findViewById(R.id.glView)
        cam = RtmpCamera2(glView, this)
        glView.holder.addCallback(this)

        val etHome = findViewById<EditText>(R.id.etHome)
        val etAway = findViewById<EditText>(R.id.etAway)
        etHome.setOnFocusChangeListener { _, _ -> refreshScoreboard() }
        etAway.setOnFocusChangeListener { _, _ -> refreshScoreboard() }

        findViewById<Button>(R.id.btnHomeGoal).setOnClickListener { homeGoals++; refreshScoreboard() }
        findViewById<Button>(R.id.btnHomeMinus).setOnClickListener { if (homeGoals > 0) homeGoals--; refreshScoreboard() }
        findViewById<Button>(R.id.btnAwayGoal).setOnClickListener { awayGoals++; refreshScoreboard() }
        findViewById<Button>(R.id.btnAwayMinus).setOnClickListener { if (awayGoals > 0) awayGoals--; refreshScoreboard() }

        val btnTimer = findViewById<Button>(R.id.btnTimer)
        btnTimer.setOnClickListener {
            timerOn = !timerOn
            btnTimer.text = if (timerOn) "থামাও" else "টাইমার"
        }

        val btnLive = findViewById<Button>(R.id.btnLive)
        btnLive.setOnClickListener {
            if (!cam.isStreaming) {
                val url = findViewById<EditText>(R.id.etUrl).text.toString().trim().trimEnd('/')
                val key = findViewById<EditText>(R.id.etKey).text.toString().trim()
                if (key.isEmpty()) { toast("Stream key দিন"); return@setOnClickListener }
                val ok = cam.prepareVideo(1280, 720, 30, 2_500_000, 0) && cam.prepareAudio()
                if (ok) {
                    cam.startStream("$url/$key")
                    btnLive.text = "LIVE বন্ধ"
                } else toast("ক্যামেরা চালু করা যায়নি")
            } else {
                cam.stopStream()
                btnLive.text = "LIVE শুরু"
            }
        }
        ui.post(tick)
    }

    private fun refreshScoreboard() {
        if (!filterReady) return
        val home = findViewById<EditText>(R.id.etHome).text.toString().ifBlank { "HOME" }
        val away = findViewById<EditText>(R.id.etAway).text.toString().ifBlank { "AWAY" }
        val bmp = Bitmap.createBitmap(900, 110, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E6101820") }
        c.drawRoundRect(RectF(0f, 0f, 900f, 110f), 24f, 24f, bg)
        val yellow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFC107") }
        c.drawRoundRect(RectF(690f, 0f, 900f, 110f), 24f, 24f, yellow)
        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 46f; typeface = Typeface.DEFAULT_BOLD }
        val dark = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 46f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        white.textAlign = Paint.Align.RIGHT
        c.drawText(home, 290f, 72f, white)
        white.textAlign = Paint.Align.CENTER
        c.drawText("$homeGoals  -  $awayGoals", 395f, 72f, white)
        white.textAlign = Paint.Align.LEFT
        c.drawText(away, 500f, 72f, white)
        val mm = "%02d".format(seconds / 60)
        val ss = "%02d".format(seconds % 60)
        c.drawText("$mm:$ss", 795f, 72f, dark)
        filter.setImage(bmp)
    }

    // --- Surface ---
    override fun surfaceCreated(holder: SurfaceHolder) {
        cam.startPreview()
        cam.getGlInterface().setFilter(filter)
        filter.setScale(45f, 9f)
        filter.setPosition(TranslateTo.TOP_LEFT)
        filterReady = true
        refreshScoreboard()
    }
    override fun surfaceChanged(holder: SurfaceHolder, f: Int, w: Int, h: Int) {}
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        if (cam.isStreaming) cam.stopStream()
        cam.stopPreview()
        filterReady = false
    }

    // --- ConnectChecker ---
    override fun onConnectionStarted(url: String) {}
    override fun onConnectionSuccess() = runOnUiThread { toast("LIVE চালু হয়েছে") }
    override fun onConnectionFailed(reason: String) = runOnUiThread {
        toast("সংযোগ ব্যর্থ: $reason")
        cam.stopStream()
        findViewById<Button>(R.id.btnLive).text = "LIVE শুরু"
    }
    override fun onNewBitrate(bitrate: Long) {}
    override fun onDisconnect() = runOnUiThread { toast("সংযোগ বিচ্ছিন্ন") }
    override fun onAuthError() = runOnUiThread { toast("Stream key ভুল") }
    override fun onAuthSuccess() {}

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_SHORT).show()

    private fun askPermissions() {
        val need = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)
            .filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (need.isNotEmpty()) ActivityCompat.requestPermissions(this, need.toTypedArray(), 1)
    }
}
