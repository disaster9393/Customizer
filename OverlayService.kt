package dv.custom

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

class OverlayService : Service() {
    private var tv: TextView? = null
    private val rc = object : BroadcastReceiver() { override fun onReceive(c: Context, i: Intent) = upd(i) }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("o", "Overlay", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "o").setContentTitle("Customizer").setSmallIcon(android.R.drawable.ic_lock_idle_charging).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(1, n)
        tv = TextView(this).apply { textSize = 20f; setTextColor(Color.WHITE); setBackgroundColor(0x88000000.toInt()); setPadding(24, 6, 24, 6) }
        val lp = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT)
            .apply { gravity = Gravity.TOP or Gravity.END; y = 8 }
        getSystemService(WindowManager::class.java).addView(tv, lp)
        registerReceiver(rc, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { upd(it) }
        return START_STICKY
    }

    private fun upd(i: Intent) {
        val real = i.getIntExtra("level", 0) * 100 / i.getIntExtra("scale", 100)
        val p = getSharedPreferences("c", 0)
        val v = p.getInt("val", 100)
        val shown = when (p.getInt("mode", 0)) { 1 -> v; 2 -> real + v; else -> real }
        tv?.text = "$shown%"
    }

    override fun onDestroy() {
        unregisterReceiver(rc)
        tv?.let { getSystemService(WindowManager::class.java).removeView(it) }
        super.onDestroy()
    }
}
