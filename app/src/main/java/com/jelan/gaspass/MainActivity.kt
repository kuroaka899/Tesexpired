package com.jelan.gaspass

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.ChipGroup
import androidx.core.content.ContextCompat
import android.graphics.Typeface
import android.util.TypedValue
import com.google.android.material.textfield.TextInputEditText
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var resultUrl: String? = null
    private var accessDialog: AlertDialog? = null

    private lateinit var etUrl: TextInputEditText
    private lateinit var btnPaste: MaterialButton
    private lateinit var btnBypass: MaterialButton
    private lateinit var btnCopy: MaterialButton
    private lateinit var btnOpen: MaterialButton
    private lateinit var btnShare: MaterialButton
    private lateinit var loadingBox: View
    private lateinit var tvError: TextView
    private lateinit var tvProvider: TextView
    private lateinit var tvResult: TextView
    private lateinit var cardResult: View
    private lateinit var providerList: LinearLayout
    private lateinit var downloader: DownloaderController
    private lateinit var tabSkip: TextView
    private lateinit var tabDl: TextView
    private lateinit var paneSkip: View
    private lateinit var paneDl: View

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        etUrl = findViewById(R.id.etUrl)
        btnPaste = findViewById(R.id.btnPaste)
        btnBypass = findViewById(R.id.btnBypass)
        btnCopy = findViewById(R.id.btnCopy)
        btnOpen = findViewById(R.id.btnOpen)
        btnShare = findViewById(R.id.btnShare)
        loadingBox = findViewById(R.id.loadingBox)
        (loadingBox as LoadingCard).setMessage(getString(R.string.bp_loading_title), getString(R.string.bp_loading_sub))
        MascotFrames.preload(this)
        providerList = findViewById(R.id.providerList)
        findViewById<TextView>(R.id.tvTitle).text = Branding.title(this)
        buildProviderList()
        tvError = findViewById(R.id.tvError)
        tvProvider = findViewById(R.id.tvProvider)
        tvResult = findViewById(R.id.tvResult)
        cardResult = findViewById(R.id.cardResult)

        downloader = DownloaderController(this, executor)
        tabSkip = findViewById(R.id.tabSkip)
        tabDl = findViewById(R.id.tabDl)
        paneSkip = findViewById(R.id.paneSkip)
        paneDl = findViewById(R.id.paneDl)
        tabSkip.setOnClickListener { selectTab(false) }
        tabDl.setOnClickListener { selectTab(true) }

        btnPaste.setOnClickListener { pasteFromClipboard() }
        btnBypass.setOnClickListener { startBypass() }
        btnCopy.setOnClickListener { copyResult() }
        btnOpen.setOnClickListener { openResult() }
        btnShare.setOnClickListener { shareResult() }

        etUrl.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_GO) {
                startBypass()
                true
            } else {
                false
            }
        }

        // Kunci akses diperiksa sebelum intent berbagi diproses agar bypass/download
        // otomatis juga tidak bisa berjalan setelah masa berlaku berakhir.
        if (enforceAccessWindow()) {
            handleSharedIntent(intent)
            if (savedInstanceState == null) DevPopup.show(this)
        }
    }

    override fun onResume() {
        super.onResume()
        enforceAccessWindow()
    }

    /**
     * Mengunci seluruh layar dengan dialog non-cancelable di luar jendela akses.
     * Return true hanya ketika aplikasi sedang berada dalam masa berlaku.
     */
    private fun enforceAccessWindow(): Boolean {
        val state = AccessWindow.currentState()
        if (state == AccessWindow.State.ACTIVE) return true
        if (accessDialog?.isShowing == true) return false

        val isExpired = state == AccessWindow.State.EXPIRED
        val dialogView = layoutInflater.inflate(R.layout.dialog_expired, null)
        dialogView.findViewById<TextView>(R.id.expiredTitle).text =
            if (isExpired) "Yahh, masa aktifnya habis!" else "Tunggu bentar yaa!"
        dialogView.findViewById<TextView>(R.id.expiredMessage).text =
            if (isExpired) {
                "Masa pakai Gaspass untuk versi ini udah selesai pada 7 Desember 2026 pukul 23.20 WITA.\\n\\n" +
                    "Mau lanjut seru-seruan? Cek saluran update buat info versi terbaru, yaa. Jangan sampai ketinggalan~"
            } else {
                "Gaspass versi ini baru bisa dipakai mulai 7 Desember 2026.\\n\\n" +
                    "Sabar sebentar yaa, nanti balik lagi dan langsung gas!"
            }

        val dialog = AlertDialog.Builder(this).setView(dialogView).setCancelable(false).create()
        dialog.setCanceledOnTouchOutside(false)
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialogView.findViewById<MaterialButton>(R.id.btnJoinUpdate).setOnClickListener {
            if (isExpired) {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(AccessWindow.UPDATE_CHANNEL)))
                } catch (_: Exception) {
                    // Dialog tetap terkunci jika tautan tidak dapat dibuka.
                }
            }
        }
        accessDialog = dialog
        dialog.setOnDismissListener { accessDialog = null }
        dialog.show()
        dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
        dialog.window?.setLayout((resources.displayMetrics.widthPixels * 0.90f).toInt(),
            ViewGroup.LayoutParams.WRAP_CONTENT)
        return false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSharedIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        executor.shutdownNow()
        downloader.destroy()
    }

    // ------------------------------------------------------------ input

    private fun handleSharedIntent(intent: Intent?) {
        if (intent == null || intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val found = Regex("https?://\\S+", RegexOption.IGNORE_CASE).find(text)?.value ?: text.trim()
        if (DownloadPlatforms.matches(found)) {
            selectTab(true)
            downloader.fetchUrl(found)
            return
        }
        selectTab(false)
        etUrl.setText(found)
        startBypass()
    }

    // ------------------------------------------------------------ tabs

    private fun selectTab(download: Boolean) {
        if (!download) downloader.pause()
        paneSkip.visibility = if (download) View.GONE else View.VISIBLE
        paneDl.visibility = if (download) View.VISIBLE else View.GONE
        styleTab(tabSkip, !download)
        styleTab(tabDl, download)
    }

    private fun styleTab(tab: TextView, active: Boolean) {
        val c = ContextCompat.getColor(this, if (active) R.color.on_gold else R.color.text_secondary)
        tab.setBackgroundResource(if (active) R.drawable.bg_tab_selected else 0)
        tab.setTextColor(c)
        tab.compoundDrawableTintList = android.content.res.ColorStateList.valueOf(c)
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = cm.primaryClip
        val text = if (clip != null && clip.itemCount > 0) {
            clip.getItemAt(0).coerceToText(this)?.toString()?.trim()
        } else {
            null
        }
        if (text.isNullOrEmpty()) {
            CuteToast.show(this, this.getString(R.string.clipboard_empty))
        } else {
            etUrl.setText(text)
            etUrl.setSelection(etUrl.text?.length ?: 0)
        }
    }

    // ------------------------------------------------------------ bypass

    private fun startBypass() {
        val input = etUrl.text?.toString()?.trim().orEmpty()
        if (input.isEmpty()) {
            showError(getString(R.string.err_empty))
            return
        }

        hideKeyboard(etUrl)
        setLoading(true)
        executor.execute {
            try {
                val result = Bypasser.bypass(input)
                runOnUiThread {
                    if (!isFinishing) showResult(result)
                }
            } catch (e: BypassException) {
                runOnUiThread {
                    if (!isFinishing) showError(e.message ?: "Terjadi kesalahan")
                }
            } catch (e: Exception) {
                runOnUiThread {
                    if (!isFinishing) showError("Terjadi kesalahan: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
    }

    private fun setLoading(loading: Boolean) {
        loadingBox.visibility = if (loading) View.VISIBLE else View.GONE
        btnBypass.isEnabled = !loading
        if (loading) {
            tvError.visibility = View.GONE
            cardResult.visibility = View.GONE
        }
    }

    private fun showResult(r: BypassResult) {
        setLoading(false)
        resultUrl = r.url
        tvProvider.text = "${r.provider.provider} • ${r.provider.hostname}"
        tvResult.text = r.url
        tvError.visibility = View.GONE
        cardResult.visibility = View.VISIBLE
    }

    private fun showError(msg: String) {
        setLoading(false)
        cardResult.visibility = View.GONE
        tvError.text = msg
        tvError.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------ provider list

    private fun dp(v: Int) = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun buildProviderList() {
        val gold = ContextCompat.getColor(this, R.color.gold)
        val white = ContextCompat.getColor(this, R.color.text_primary)
        Providers.all.forEach { p ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundResource(R.drawable.bg_card)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(10) }
            }
            card.addView(TextView(this).apply {
                text = p.name
                setTextColor(white)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                setTypeface(typeface, Typeface.BOLD)
            })
            val group = ChipGroup(this).apply {
                chipSpacingHorizontal = dp(6)
                chipSpacingVertical = dp(6)
                setPadding(0, dp(8), 0, 0)
            }
            p.domains.forEach { d ->
                group.addView(TextView(this).apply {
                    text = d
                    setTextColor(gold)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setBackgroundResource(R.drawable.bg_domain)
                    setPadding(dp(10), dp(5), dp(10), dp(5))
                })
            }
            card.addView(group)
            providerList.addView(card)
        }
    }

    // ------------------------------------------------------------ result actions

    private fun copyResult() {
        val url = resultUrl ?: return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Gaspass", url))
        CuteToast.show(this, this.getString(R.string.copied))
    }

    private fun openResult() {
        val url = resultUrl ?: return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            CuteToast.show(this, this.getString(R.string.err_no_browser))
        }
    }

    private fun shareResult() {
        val url = resultUrl ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, url)
        }
        startActivity(Intent.createChooser(send, getString(R.string.btn_share)))
    }
}
