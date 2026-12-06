package com.example.vpnrotator;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.Build;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

public class RotatorService extends Service {

    private static final String CH = "rotator";
    static volatile String status = "متوقف";
    private volatile boolean stop = false;
    private volatile String current = null;
    private Thread worker;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startAsForeground();
        if (worker == null || !worker.isAlive()) {
            stop = false;
            worker = new Thread(this::loop, "rotator");
            worker.start();
        }
        return START_STICKY;
    }

    private Notification buildNotification(String title, String text) {
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, CH)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .setContentIntent(pi)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .build();
    }

    private void startAsForeground() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(
                new NotificationChannel(CH, "VPN Rotator", NotificationManager.IMPORTANCE_LOW));
        Notification n = buildNotification("VpnRotator يعمل", "مراقبة أنفاق WireGuard");
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(1, n);
        }
    }

    private void setStatus(String s) {
        status = s;
        if (stop) return;
        String c = current;
        String title = c != null ? "VPN: " + c : "VpnRotator";
        getSystemService(NotificationManager.class).notify(1, buildNotification(title, s));
    }

    private List<String> loadNames() {
        List<String> out = new ArrayList<>();
        SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
        String text = null;
        String u = sp.getString("file_uri", "");
        if (!u.isEmpty()) {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    getContentResolver().openInputStream(Uri.parse(u))))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = r.readLine()) != null) sb.append(line).append('\n');
                text = sb.toString();
            } catch (Exception e) {
                text = null;
            }
        }
        if (text == null) text = sp.getString("names", "");
        for (String s : text.split("\n")) {
            s = s.trim();
            if (s.isEmpty() || s.startsWith("#")) continue;
            if (s.endsWith(".conf")) s = s.substring(0, s.length() - 5);
            out.add(s);
        }
        return out;
    }

    private void loop() {
        try {
            SharedPreferences sp = getSharedPreferences("cfg", MODE_PRIVATE);
            long interval = sp.getInt("interval", 30) * 1000L;
            List<String> names = loadNames();
            if (names.isEmpty()) {
                setStatus("أضف أسماء الأنفاق أولاً");
                return;
            }

            setStatus("إطفاء كل الأنفاق وقياس الآي بي الحقيقي...");
            for (String n : names) send(n, false);
            Thread.sleep(4000);
            String base = fetchIp();
            if (base == null) base = "";

            int idx = 0;
            while (!stop) {
                names = loadNames();
                if (names.isEmpty()) {
                    setStatus("قائمة الأنفاق فارغة");
                    Thread.sleep(interval);
                    continue;
                }

                if (current != null) {
                    String ip = fetchIp();
                    if (ip != null && !ip.equals(base)) {
                        setStatus("متصل: " + current + "\nIP: " + ip);
                        Thread.sleep(interval);
                        continue;
                    }
                    setStatus("فشل " + current + "، جاري التبديل...");
                    send(current, false);
                    current = null;
                    Thread.sleep(1500);
                }

                boolean found = false;
                for (int t = 0; t < names.size() && !stop; t++) {
                    String n = names.get(idx % names.size());
                    idx++;
                    setStatus("تجربة: " + n);
                    send(n, true);
                    Thread.sleep(7000);
                    String ip = fetchIp();
                    if (ip != null && !ip.equals(base)) {
                        current = n;
                        setStatus("متصل: " + n + "\nIP: " + ip);
                        found = true;
                        break;
                    }
                    send(n, false);
                    Thread.sleep(1500);
                }

                if (!stop) {
                    if (!found) setStatus("كل الأنفاق فشلت. إعادة المحاولة...");
                    Thread.sleep(interval);
                }
            }
        } catch (InterruptedException ignored) {
        }
    }

    private String fetchIp() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL("https://api.ipify.org").openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            if (c.getResponseCode() != 200) return null;
            BufferedReader r = new BufferedReader(new InputStreamReader(c.getInputStream()));
            String s = r.readLine();
            r.close();
            return s == null ? null : s.trim();
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private void send(String name, boolean up) {
        Intent i = new Intent("com.wireguard.android.action.SET_TUNNEL_" + (up ? "UP" : "DOWN"));
        i.setPackage("com.wireguard.android");
        i.putExtra("tunnel", name);
        sendBroadcast(i);
    }

    @Override
    public void onDestroy() {
        stop = true;
        if (worker != null) worker.interrupt();
        if (current != null) send(current, false);
        status = "متوقف";
        getSystemService(NotificationManager.class).cancel(1);
        super.onDestroy();
    }
            }
