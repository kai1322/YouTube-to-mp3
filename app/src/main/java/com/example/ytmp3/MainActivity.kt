package com.example.ytmp3

import android.app.Activity
import android.content.ContentValues
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var input: EditText
    private lateinit var button: Button
    private lateinit var status: TextView
    private var ready = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val pad = (24 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, pad, pad, pad)
        }
        input = EditText(this).apply {
            hint = "วางลิงก์ YouTube ที่นี่"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
        }
        button = Button(this).apply {
            text = "ดาวน์โหลด MP3"
            isEnabled = false
            setOnClickListener { startDownload() }
        }
        status = TextView(this).apply {
            text = "กำลังเตรียมระบบ..."
            textSize = 15f
            setPadding(0, pad / 2, 0, 0)
        }
        root.addView(input)
        root.addView(button)
        root.addView(status)
        setContentView(root)

        // เตรียม yt-dlp + ffmpeg ครั้งแรก
        thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        application, YoutubeDL.UpdateChannel.STABLE
                    )
                } catch (_: Exception) { /* อัปเดตไม่ได้ก็ใช้ตัวเดิม */ }
                ready = true
                setStatus("พร้อมใช้งาน ✅", true)
            } catch (e: Exception) {
                setStatus("เตรียมระบบไม่สำเร็จ: ${e.message}", false)
            }
        }
    }

    private fun setStatus(text: String, enableButton: Boolean) = runOnUiThread {
        status.text = text
        button.isEnabled = enableButton && ready
    }

    private fun startDownload() {
        val url = input.text.toString().trim()
        if (url.isEmpty()) {
            status.text = "กรุณาวางลิงก์ก่อน"
            return
        }
        button.isEnabled = false
        status.text = "⏳ กำลังโหลด..."

        thread {
            try {
                val tmp = File(cacheDir, "dl").apply { deleteRecursively(); mkdirs() }
                val req = YoutubeDLRequest(url).apply {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("--no-playlist")
                    addOption("-o", tmp.absolutePath + "/%(title)s.%(ext)s")
                }
                YoutubeDL.getInstance().execute(req, null) { progress, _, _ ->
                    runOnUiThread { status.text = "⏳ กำลังโหลด ${progress.toInt()}%" }
                }

                val mp3 = tmp.listFiles()?.firstOrNull { it.extension == "mp3" }
                    ?: throw Exception("ไม่พบไฟล์ mp3")

                val values = ContentValues().apply {
                    put(MediaStore.Audio.Media.DISPLAY_NAME, mp3.name)
                    put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
                    put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
                }
                val uri = contentResolver.insert(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values
                ) ?: throw Exception("บันทึกไฟล์ไม่ได้")
                contentResolver.openOutputStream(uri)!!.use { out ->
                    mp3.inputStream().use { it.copyTo(out) }
                }
                tmp.deleteRecursively()
                setStatus("✅ เสร็จแล้ว! ไฟล์อยู่ในโฟลเดอร์ Music\n${mp3.name}", true)
            } catch (e: Exception) {
                setStatus("❌ ผิดพลาด: ${e.message?.take(150)}", true)
            }
        }
    }
}
