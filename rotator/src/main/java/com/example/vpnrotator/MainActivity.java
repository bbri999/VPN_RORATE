package com.example.vpnrotator;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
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
    private static final int PICK = 42;
    private TextView statusView;
    private TextView fileView;
    private SharedPreferences sp;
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
        sp = getSharedPreferences("cfg", MODE_PRIVATE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        root.setPadding(pad, pad * 2, pad, pad);

        Button pick = new Button(this);
        pick.setText("اختيار ملف الأنفاق (txt)");
        pick.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            startActivityForResult(i, PICK);
        });
        root.addView(pick);

        fileView = new TextView(this);
        root.addView(fileView);

        Button clear = new Button(this);
        clear.setText("إلغاء الملف (استخدام النص)");
        clear.setOnClickListener(v -> {
            sp.edit().remove("file_uri").apply();
            updateFileView();
        });
        root.addView(clear);

        TextView t1 = new TextView(this);
        t1.setText("أو اكتب أسماء الأنفاق هنا (اسم في كل سطر)");
        t1.setPadding(0, pad, 0, 0);
        root.addView(t1);

        final EditText names = new EditText(this);
        names.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        names.setMinLines(5);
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
            startForegroundService(new Intent(this, RotatorService.class));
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
        updateFileView();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri u = data.getData();
            try {
                getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            sp.edit().putString("file_uri", u.toString()).apply();
            updateFileView();
        }
    }

    private void updateFileView() {
        String u = sp.getString("file_uri", "");
        if (u.isEmpty()) {
            fileView.setText("لم يتم اختيار ملف (يُستخدم النص أدناه)");
        } else {
            fileView.setText("الملف المختار: " + Uri.parse(u).getLastPathSegment());
        }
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
