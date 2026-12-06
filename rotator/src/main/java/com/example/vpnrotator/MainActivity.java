package com.example.vpnrotator;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {

    private static final String CTRL = "com.wireguard.android.permission.CONTROL_TUNNELS";
    private TextView statusView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresher = new Runnable() {
        @Override
        public void run() {
            statusView.setText(RotatorService.status);
            handler.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        final SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad * 2, pad, pad);

        TextView t1 = new TextView(this);
        t1.setText("أسماء الأنفاق في WireGuard (اسم في كل سطر، نفس الاسم بالضبط)");
        root.addView(t1);

        final EditText names = new EditText(this);
        names.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        names.setMinLines(6);
        names.setGravity(Gravity.TOP);
        names.setText(sp.getString("names", ""));
        root.addView(names);

        TextView t2 = new TextView(this);
        t2.setText("فترة الفحص بالثواني");
        root.addView(t2);

        final EditText interval = new EditText(this);
        interval.setInputType(InputType.TYPE_CLASS_NUMBER);
        interval.setText(String.valueOf(sp.getInt("interval", 30)));
        root.addView(interval);

        Button start = new Button(this);
        start.setText("تشغيل");
        start.setOnClickListener(v -> {
            if (!hasPerm()) {
                if (Build.VERSION.SDK_INT >= 23) {
                    requestPermissions(new String[]{CTRL, Manifest.permission.POST_NOTIFICATIONS}, 1);
                }
                Toast.makeText(this, "امنح الصلاحية ثم اضغط تشغيل مرة ثانية", Toast.LENGTH_LONG).show();
                return;
            }
            int sec;
            try {
                sec = Integer.parseInt(interval.getText().toString().trim());
            } catch (Exception e) {
                sec = 30;
            }
            if (sec < 10) sec = 10;
            sp.edit()
                    .putString("names", names.getText().toString())
                    .putInt("interval", sec)
                    .apply();
            Intent i = new Intent(this, RotatorService.class);
            startForegroundService(i);
        });
        root.addView(start);

        Button stop = new Button(this);
        stop.setText("إيقاف");
        stop.setOnClickListener(v -> stopService(new Intent(this, RotatorService.class)));
        root.addView(stop);

        statusView = new TextView(this);
        statusView.setTextSize(16);
        statusView.setPadding(0, pad, 0, 0);
        root.addView(statusView);

        setContentView(root);
    }

    private boolean hasPerm() {
        return checkSelfPermission(CTRL) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(refresher);
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(refresher);
    }
}
