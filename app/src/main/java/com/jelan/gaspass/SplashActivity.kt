package com.jelan.gaspass

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.drawable.AnimationDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.progressindicator.LinearProgressIndicator

class SplashActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private val messages = listOf("Memuat", "Menyiapkan layanan", "Hampir siap")
    private var tick = 0
    private var finished = false
    private lateinit var tvLoading: TextView
    private val animators = mutableListOf<ValueAnimator>()

    private val dotsRunnable = object : Runnable {
        override fun run() {
            val msgIndex = ((tick / 4) % messages.size).coerceAtMost(messages.size - 1)
            tvLoading.text = messages[msgIndex] + ".".repeat(tick % 4)
            tick++
            handler.postDelayed(this, 280)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Gaspass)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_splash)

        // Kalau dibuka lewat menu Bagikan, langsung teruskan ke layar utama
        if (intent?.action == Intent.ACTION_SEND) {
            goMain()
            return
        }

        val ivMascot = findViewById<ImageView>(R.id.ivMascot)
        val tvTitle = findViewById<TextView>(R.id.tvSplashTitle)
        val progress = findViewById<LinearProgressIndicator>(R.id.splashProgress)
        tvLoading = findViewById(R.id.tvSplashLoading)

        tvTitle.text = Branding.title(this)

        (ivMascot.drawable as? AnimationDrawable)?.start()

        // Maskot melayang naik-turun
        ObjectAnimator.ofFloat(ivMascot, "translationY", 0f, -18f).apply {
            duration = 700
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            interpolator = AccelerateDecelerateInterpolator()
            start()
            animators.add(this)
        }

        // Fade-in judul
        tvTitle.alpha = 0f
        tvTitle.animate().alpha(1f).setDuration(600).start()

        // Progress bar bergerak sampai penuh
        ValueAnimator.ofInt(0, 100).apply {
            duration = 2400
            interpolator = LinearInterpolator()
            addUpdateListener { progress.setProgressCompat(it.animatedValue as Int, false) }
            start()
            animators.add(this)
        }

        handler.post(dotsRunnable)
        handler.postDelayed({ goMain() }, 2600)
    }

    private fun goMain() {
        if (finished) return
        finished = true
        val next = Intent(this, MainActivity::class.java)
        intent?.let {
            next.action = it.action
            next.type = it.type
            it.getStringExtra(Intent.EXTRA_TEXT)?.let { t -> next.putExtra(Intent.EXTRA_TEXT, t) }
        }
        startActivity(next)
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
        animators.forEach { it.cancel() }
    }
}

object Branding {
    /** "Gass" putih + "pass" emas, sesuai logo. */
    fun title(context: android.content.Context): CharSequence {
        val s = SpannableString("Gasspass")
        s.setSpan(
            ForegroundColorSpan(ContextCompat.getColor(context, R.color.gold)),
            4, s.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return s
    }
}
