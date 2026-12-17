package com.example.ytmp3

import android.app.Activity
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.text.InputType
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var input: EditText
    private lateinit var button: Button
    private lateinit var pickButton: Button
    private lateinit var bgButton: Button
    private lateinit var preview: ImageView
    private lateinit var status: TextView
    private var ready = false
    private val pickVideoCode = 1001
    private val pickImageCode = 1002

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val d = resources.displayMetrics.density
        val pad = (24 * d).toInt()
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
        val or = TextView(this).apply {
            text = "— หรือ —"
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, 0)
        }
        pickButton = Button(this).apply {
            text = "เลือกวิดีโอจากเครื่อง → MP3"
            isEnabled = false
            setOnClickListener { pickVideo() }
        }
        val divider = TextView(this).apply {
            text = "━━━━━━━━━━━━"
            gravity = Gravity.CENTER
            setPadding(0, pad / 2, 0, pad / 2)
        }
        bgButton = Button(this).apply {
            text = "ลบพื้นหลังรูป (PNG โปร่งใส)"
            setOnClickListener { pickImage() }
        }
        preview = ImageView(this).apply {
            setBackgroundColor(0xFFCCCCCC.toInt())
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, (260 * d).toInt()
            ).apply { topMargin = pad / 2 }
            visibility = android.view.View.GONE
        }
        status = TextView(this).apply {
            text = "กำลังเตรียมระบบ..."
            textSize = 15f
            setPadding(0, pad / 2, 0, 0)
        }
        root.addView(input)
        root.addView(button)
        root.addView(or)
        root.addView(pickButton)
        root.addView(divider)
        root.addView(bgButton)
        root.addView(preview)
        root.addView(status)
        setContentView(ScrollView(this).apply {
            isFillViewport = true
            addView(root)
        })

        thread {
            try {
                YoutubeDL.getInstance().init(application)
                FFmpeg.getInstance().init(application)
                try {
                    YoutubeDL.getInstance().updateYoutubeDL(
                        application, YoutubeDL.UpdateChannel.STABLE
                    )
                } catch (_: Exception) { }
                ready = true
                setStatus("พร้อมใช้งาน ✅", true)
            } catch (e: Exception) {
                setStatus("เตรียมระบบ MP3 ไม่สำเร็จ: ${e.message}", false)
                runOnUiThread { bgButton.isEnabled = true }
            }
        }
    }

    private fun setStatus(text: String, enable: Boolean) = runOnUiThread {
        status.text = text
        button.isEnabled = enable && ready
        pickButton.isEnabled = enable && ready
        bgButton.isEnabled = enable
    }

    private fun setBusy(text: String) = setStatus(text, false)

    // ---------- โหลดจากลิงก์ ----------
    private fun startDownload() {
        val url = input.text.toString().trim()
        if (url.isEmpty()) {
            status.text = "กรุณาวางลิงก์ก่อน"
            return
        }
        setBusy("⏳ กำลังโหลด...")

        thread {
            try {
                val tmp = freshWorkDir()
                val req = YoutubeDLRequest(url).apply {
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("--no-playlist")
                    addOption("-o", tmp.absolutePath + "/%(title)s.%(ext)s")
                }
                runWithProgress(req)
                val mp3 = tmp.listFiles()?.firstOrNull { it.extension == "mp3" }
                    ?: throw Exception("ไม่พบไฟล์ mp3")
                saveToMusic(mp3, mp3.name)
                tmp.deleteRecursively()
                setStatus("✅ เสร็จแล้ว! ไฟล์อยู่ในโฟลเดอร์ Music\n${mp3.name}", true)
            } catch (e: Exception) {
                setStatus("❌ ผิดพลาด: ${e.message?.take(150)}", true)
            }
        }
    }

    // ---------- เลือกไฟล์ ----------
    private fun pickVideo() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "video/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(i, "เลือกวิดีโอ"), pickVideoCode)
    }

    private fun pickImage() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(i, "เลือกรูป"), pickImageCode)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            pickVideoCode -> convertLocal(uri)
            pickImageCode -> removeBackground(uri)
        }
    }

    private fun displayName(uri: Uri): String? =
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (c.moveToFirst() && idx >= 0) c.getString(idx) else null
        }

    // ---------- แปลงวิดีโอในเครื่อง ----------
    private fun convertLocal(uri: Uri) {
        setBusy("⏳ กำลังเตรียมไฟล์วิดีโอ...")
        thread {
            try {
                val name = displayName(uri) ?: "video.mp4"
                val base = name.substringBeforeLast('.')
                val ext = name.substringAfterLast('.', "mp4")
                val work = freshWorkDir()

                val src = File(work, "input.$ext")
                contentResolver.openInputStream(uri)!!.use { ins ->
                    src.outputStream().use { ins.copyTo(it) }
                }

                val req = YoutubeDLRequest("file://" + src.absolutePath).apply {
                    addOption("--enable-file-urls")
                    addOption("-x")
                    addOption("--audio-format", "mp3")
                    addOption("-o", work.absolutePath + "/output.%(ext)s")
                }
                setBusy("⏳ กำลังแปลงเป็น MP3...")
                runWithProgress(req)

                val mp3 = File(work, "output.mp3")
                if (!mp3.exists()) throw Exception("แปลงไม่สำเร็จ")
                saveToMusic(mp3, "$base.mp3")
                work.deleteRecursively()
                setStatus("✅ แปลงเสร็จแล้ว! ไฟล์อยู่ในโฟลเดอร์ Music\n$base.mp3", true)
            } catch (e: Exception) {
                setStatus("❌ ผิดพลาด: ${e.message?.take(150)}", true)
            }
        }
    }

    // ---------- ลบพื้นหลังรูป ----------
    private fun removeBackground(uri: Uri) {
        setBusy("⏳ กำลังลบพื้นหลัง... (ครั้งแรกอาจต้องโหลดโมเดล ต้องต่อเน็ต)")
        thread {
            try {
                val base = (displayName(uri) ?: "image").substringBeforeLast('.')

                val source = ImageDecoder.createSource(contentResolver, uri)
                val bmp = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val m = maxOf(info.size.width, info.size.height)
                    if (m > 2048) {
                        val s = 2048f / m
                        decoder.setTargetSize(
                            (info.size.width * s).toInt(),
                            (info.size.height * s).toInt()
                        )
                    }
                }

                val options = SubjectSegmenterOptions.Builder()
                    .enableForegroundBitmap()
                    .build()
                val segmenter = SubjectSegmentation.getClient(options)
                val result = Tasks.await(segmenter.process(InputImage.fromBitmap(bmp, 0)))
                segmenter.close()

                val fg = result.foregroundBitmap
                    ?: throw Exception("ไม่พบวัตถุในรูป")

                saveToPictures(fg, "${base}_nobg.png")
                runOnUiThread {
                    preview.setImageBitmap(fg)
                    preview.visibility = android.view.View.VISIBLE
                }
                setStatus("✅ เสร็จแล้ว! ไฟล์ PNG อยู่ในโฟลเดอร์ Pictures\n${base}_nobg.png", true)
            } catch (e: Exception) {
                setStatus("❌ ผิดพลาด: ${e.message?.take(150)}", true)
            }
        }
    }

    // ---------- ตัวช่วย ----------
    private fun freshWorkDir(): File =
        File(cacheDir, "dl").apply { deleteRecursively(); mkdirs() }

    private fun runWithProgress(req: YoutubeDLRequest) {
        YoutubeDL.getInstance().execute(req, null) { progress, _, _ ->
            runOnUiThread { status.text = "⏳ กำลังทำงาน ${progress.toInt().coerceAtLeast(0)}%" }
        }
    }

    private fun saveToMusic(file: File, displayName: String) {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC)
        }
        val uri = contentResolver.insert(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values
        ) ?: throw Exception("บันทึกไฟล์ไม่ได้")
        contentResolver.openOutputStream(uri)!!.use { out ->
            file.inputStream().use { it.copyTo(out) }
        }
    }

    private fun saveToPictures(bitmap: Bitmap, displayName: String) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
        }
        val uri = contentResolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
        ) ?: throw Exception("บันทึกรูปไม่ได้")
        contentResolver.openOutputStream(uri)!!.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
    }
}
