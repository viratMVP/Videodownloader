package com.example.videodl

import android.Manifest
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var urlInput: EditText
    private lateinit var pasteBtn: Button
    private lateinit var downloadBtn: Button
    private lateinit var cancelBtn: Button
    private lateinit var updateBtn: Button
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView

    private val executor = Executors.newSingleThreadExecutor()
    private val processId = "video_download"

    @Volatile
    private var busy = false

    @Volatile
    private var cancelled = false

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startDownload() else setStatus("Storage permission nahi mili, isliye save nahi ho sakta.")
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        urlInput = findViewById(R.id.urlInput)
        pasteBtn = findViewById(R.id.pasteBtn)
        downloadBtn = findViewById(R.id.downloadBtn)
        cancelBtn = findViewById(R.id.cancelBtn)
        updateBtn = findViewById(R.id.updateBtn)
        progressBar = findViewById(R.id.progressBar)
        statusText = findViewById(R.id.statusText)

        pasteBtn.setOnClickListener { pasteFromClipboard() }
        downloadBtn.setOnClickListener { onDownloadClicked() }
        cancelBtn.setOnClickListener {
            cancelled = true
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
        updateBtn.setOnClickListener { updateEngine() }

        setBusy(false)
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    // Kisi aur app se "Share" karne par link yahin aata hai aur download turant shuru ho jata hai
    private fun handleIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("text/") == true) {
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val url = extractUrl(text) ?: return
            urlInput.setText(url)
            onDownloadClicked()
        }
    }

    private fun pasteFromClipboard() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        val url = extractUrl(text)
        if (url != null) {
            urlInput.setText(url)
        } else {
            Toast.makeText(this, "Clipboard mein koi link nahi mila", Toast.LENGTH_SHORT).show()
        }
    }

    private fun extractUrl(text: String): String? =
        Regex("https?://\\S+").find(text)?.value

    private fun onDownloadClicked() {
        if (busy) return
        if (extractUrl(urlInput.text.toString()) == null) {
            Toast.makeText(this, "Pehle video ka link paste karo", Toast.LENGTH_SHORT).show()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        startDownload()
    }

    private fun startDownload() {
        val url = extractUrl(urlInput.text.toString()) ?: return
        if (!App.ready) {
            val err = App.initError
            setStatus(
                if (err != null) "Engine start nahi hua: $err"
                else "Engine abhi tayyar ho raha hai, 5-10 second baad dobara try karo."
            )
            return
        }

        cancelled = false
        setBusy(true)
        setProgress(0f)
        setStatus("Shuru ho raha hai...")

        executor.execute {
            val tmpDir = File(getExternalFilesDir(null) ?: filesDir, "tmp_download")
            tmpDir.deleteRecursively()
            tmpDir.mkdirs()
            try {
                val request = YoutubeDLRequest(url)
                request.addOption("--no-playlist")
                request.addOption("-f", "bv*[ext=mp4]+ba[ext=m4a]/b[ext=mp4]/bv*+ba/b")
                request.addOption("--merge-output-format", "mp4")
                request.addOption("-o", tmpDir.absolutePath + "/%(title).100B [%(id)s].%(ext)s")

                YoutubeDL.getInstance().execute(request = request, processId = processId) { progress, eta, _ ->
                    runOnUiThread {
                        setProgress(progress)
                        setStatus("Download ho raha hai... ${progress.toInt().coerceIn(0, 100)}%  (ETA ${eta}s)")
                    }
                }

                val file = tmpDir.listFiles()
                    ?.filter { it.isFile && it.extension.lowercase() !in listOf("part", "ytdl", "temp") }
                    ?.maxByOrNull { it.length() }
                    ?: throw IllegalStateException("Download hui file nahi mili")

                runOnUiThread { setStatus("Phone mein save ho raha hai...") }
                val savedAt = saveToDownloads(file)
                runOnUiThread {
                    setProgress(100f)
                    setStatus("Ho gaya ✅\nSaved: $savedAt")
                }
            } catch (e: Exception) {
                val msg = if (cancelled) "Cancel kar diya gaya."
                else "Error: " + (e.message?.lines()?.lastOrNull { it.isNotBlank() } ?: e.toString()).take(300)
                runOnUiThread { setStatus(msg) }
            } finally {
                tmpDir.deleteRecursively()
                runOnUiThread { setBusy(false) }
            }
        }
    }

    // Video ko phone ke Downloads/VideoDL folder mein daalta hai
    private fun saveToDownloads(file: File): String {
        val mime = MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase()) ?: "video/mp4"

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/VideoDL")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Downloads folder mein file nahi bana paya")
            resolver.openOutputStream(uri)!!.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            "Downloads/VideoDL/${file.name}"
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "VideoDL"
            )
            dir.mkdirs()
            val dest = File(dir, file.name)
            file.copyTo(dest, overwrite = true)
            sendBroadcast(
                Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE).setData(android.net.Uri.fromFile(dest))
            )
            "Downloads/VideoDL/${file.name}"
        }
    }

    // yt-dlp aksar update hota hai kyunki sites badalti rehti hain. Download fail ho toh yeh dabao.
    private fun updateEngine() {
        if (busy) return
        if (!App.ready) {
            setStatus("Engine abhi tayyar nahi hai.")
            return
        }
        setBusy(true)
        setStatus("yt-dlp update ho raha hai...")
        executor.execute {
            try {
                val result = YoutubeDL.getInstance().updateYoutubeDL(applicationContext)
                runOnUiThread { setStatus("Update ho gaya: $result") }
            } catch (e: Exception) {
                runOnUiThread { setStatus("Update fail: ${e.message}") }
            } finally {
                runOnUiThread { setBusy(false) }
            }
        }
    }

    private fun setBusy(b: Boolean) {
        busy = b
        downloadBtn.isEnabled = !b
        updateBtn.isEnabled = !b
        cancelBtn.isEnabled = b
    }

    private fun setProgress(p: Float) {
        progressBar.progress = p.toInt().coerceIn(0, 100)
    }

    private fun setStatus(s: String) {
        statusText.text = s
    }
}
