package dv.custom

import android.Manifest
import android.app.Activity
import android.app.WallpaperManager
import android.content.*
import android.content.pm.ShortcutManager
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.text.InputType
import android.widget.*
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val ui = Handler(Looper.getMainLooper())
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun dl(u: String, f: (Bitmap) -> Unit) = thread {
        try {
            val b = BitmapFactory.decodeStream(URL(u.trim()).openStream())
            ui.post { try { f(b); toast("Готово") } catch (e: Exception) { toast("Ошибка: ${e.message}") } }
        } catch (e: Exception) { ui.post { toast("Ошибка: ${e.message}") } }
    }

    private fun overlay(mode: Int, v: Int) {
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            toast("Разреши показ поверх других окон и нажми снова"); return
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        getSharedPreferences("c", 0).edit().putInt("mode", mode).putInt("val", v).apply()
        startForegroundService(Intent(this, OverlayService::class.java))
    }

    private fun pick(k: Int) {
        if (!Settings.System.canWrite(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            toast("Разреши изменение настроек и нажми снова"); return
        }
        startActivityForResult(Intent(Intent.ACTION_GET_CONTENT).setType("audio/*"), k)
    }

    override fun onActivityResult(k: Int, r: Int, d: Intent?) {
        val src = d?.data ?: return
        try {
            val (dir, rt) = when (k) {
                1 -> "Ringtones" to RingtoneManager.TYPE_RINGTONE
                2 -> "Notifications" to RingtoneManager.TYPE_NOTIFICATION
                else -> "Alarms" to RingtoneManager.TYPE_ALARM
            }
            val cv = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, "custom_${System.currentTimeMillis()}")
                put(MediaStore.Audio.Media.MIME_TYPE, contentResolver.getType(src) ?: "audio/mpeg")
                put(MediaStore.Audio.Media.RELATIVE_PATH, dir)
                put(MediaStore.Audio.Media.IS_RINGTONE, k == 1)
                put(MediaStore.Audio.Media.IS_NOTIFICATION, k == 2)
                put(MediaStore.Audio.Media.IS_ALARM, k == 3)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val dst = contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv)!!
            contentResolver.openInputStream(src)!!.use { i -> contentResolver.openOutputStream(dst)!!.use { o -> i.copyTo(o) } }
            cv.clear(); cv.put(MediaStore.Audio.Media.IS_PENDING, 0)
            contentResolver.update(dst, cv, null, null)
            RingtoneManager.setActualDefaultRingtoneUri(this, rt, dst)
            toast("Звук установлен")
        } catch (e: Exception) { toast("Ошибка: ${e.message}") }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 48, 32, 32) }
        setContentView(ScrollView(this).apply { addView(root) })
        fun t(s: String) = TextView(this).apply { text = s; textSize = 18f; setPadding(0, 40, 0, 8) }.also { root.addView(it) }
        fun btn(s: String, f: () -> Unit) = Button(this).apply { text = s; setOnClickListener { f() } }.also { root.addView(it) }
        fun edit(h: String) = EditText(this).apply { hint = h; setSingleLine() }.also { root.addView(it) }

        t("🔋 Процент батареи (оверлей)")
        val bv = edit("Число %"); bv.inputType = InputType.TYPE_CLASS_NUMBER
        val n = { bv.text.toString().toIntOrNull() ?: 100 }
        btn("Показывать фиксированный %") { overlay(1, n()) }
        btn("Реальный % + число") { overlay(2, n()) }
        btn("Нормализация (реальный %)") { overlay(0, 0) }
        btn("Убрать оверлей") { stopService(Intent(this, OverlayService::class.java)) }

        t("🖼 Обои по ссылке")
        val wu = edit("URL картинки")
        btn("Скачать и поставить обои") { dl(wu.text.toString()) { WallpaperManager.getInstance(this).setBitmap(it) } }

        t("🎨 Иконка приложения по ссылке")
        val pm = packageManager
        val apps = pm.getInstalledApplications(0).filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .sortedBy { pm.getApplicationLabel(it).toString() }
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, apps.map { pm.getApplicationLabel(it).toString() })
        root.addView(sp)
        val iu = edit("URL иконки (png)")
        btn("Создать ярлык с новой иконкой") {
            val a = apps[sp.selectedItemPosition]
            dl(iu.text.toString()) { bmp ->
                val sc = ShortcutInfo.Builder(this, "s${System.currentTimeMillis()}")
                    .setShortLabel(pm.getApplicationLabel(a).toString())
                    .setIcon(Icon.createWithBitmap(Bitmap.createScaledBitmap(bmp, 192, 192, true)))
                    .setIntent(pm.getLaunchIntentForPackage(a.packageName)!!).build()
                getSystemService(ShortcutManager::class.java).requestPinShortcut(sc, null)
            }
        }

        t("🔊 Звуки (из файла)")
        btn("Рингтон") { pick(1) }
        btn("Уведомление") { pick(2) }
        btn("Будильник") { pick(3) }

        t("📢 Громкость выше предела (визуально)")
        val am = getSystemService(AudioManager::class.java)
        val mx = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val vt = t("")
        val sb = SeekBar(this).apply { max = 300; progress = am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / mx }
        vt.text = "Громкость: ${sb.progress}%"
        sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, u: Boolean) {
                vt.text = "Громкость: $p%"
                if (u) am.setStreamVolume(AudioManager.STREAM_MUSIC, mx * minOf(p, 100) / 100, 0)
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        root.addView(sb)
    }
}
