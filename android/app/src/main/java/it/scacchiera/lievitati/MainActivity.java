package it.scacchiera.lievitati;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

/** Contenitore dell'app web Lievitati Scacchiera: la pagina resta su GitHub Pages,
 *  l'app aggiunge avvisi programmati nel telefono, salvataggio file e foto dalla fotocamera. */
public class MainActivity extends Activity {
    static final String URL = "https://ravazzz.github.io/pizza/";
    static final int REQ_FILE = 1, REQ_NOTIF = 2, REQ_CAM = 3, REQ_CAMFILE = 4;
    PermissionRequest pendingPerm;
    Intent pendingChooser, pendingPlain;
    WebView wv;
    ValueCallback<Uri[]> fileCb;
    Uri photoUri;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.parseColor("#f6f1ea"));
        getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        Alarms.channel(this);
        wv = new WebView(this);
        WebSettings s = wv.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(online() ? WebSettings.LOAD_DEFAULT : WebSettings.LOAD_CACHE_ELSE_NETWORK);
        wv.addJavascriptInterface(new Bridge(), "Native");
        wv.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("ravazzz.github.io".equals(u.getHost()) && u.getPath() != null && u.getPath().startsWith("/pizza")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
        });
        wv.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(PermissionRequest req) {
                runOnUiThread(() -> {
                    ArrayList<String> need = new ArrayList<>();
                    for (String r : req.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.CAMERA);
                        if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.RECORD_AUDIO);
                    }
                    if (need.isEmpty()) { req.grant(req.getResources()); return; }
                    if (pendingPerm != null) pendingPerm.deny();
                    pendingPerm = req;
                    requestPermissions(need.toArray(new String[0]), REQ_CAM);
                });
            }
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                Intent pick = p.createIntent();
                boolean img = false, vid = false;
                for (String t : p.getAcceptTypes()) { if (t != null && t.startsWith("image")) img = true; if (t != null && t.startsWith("video")) vid = true; }
                Intent chooser = Intent.createChooser(pick, img ? "Foto" : "Scegli il file");
                photoUri = null;
                if (img) {
                    try {
                        File dir = new File(getCacheDir(), "foto");
                        dir.mkdirs();
                        File f = new File(dir, "f" + System.currentTimeMillis() + ".jpg");
                        photoUri = PhotoProvider.uriFor(f);
                        Intent cam = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                        cam.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
                        cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        if (p.isCaptureEnabled()) chooser = cam;
                        else chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                    } catch (Exception e) { photoUri = null; }
                } else if (vid) {
                    try {
                        File dir = new File(getCacheDir(), "foto");
                        dir.mkdirs();
                        File[] old = dir.listFiles();
                        if (old != null) for (File x : old) if (System.currentTimeMillis() - x.lastModified() > 3600000L) x.delete();
                        File f = new File(dir, "v" + System.currentTimeMillis() + ".mp4");
                        photoUri = PhotoProvider.uriFor(f);
                        Intent cam = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
                        cam.putExtra(MediaStore.EXTRA_OUTPUT, photoUri);
                        cam.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        chooser = Intent.createChooser(pick, "Video");
                        if (p.isCaptureEnabled()) chooser = cam;
                        else chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, new Intent[]{cam});
                    } catch (Exception e) { photoUri = null; }
                }
                if ((img || vid) && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                    pendingChooser = chooser;
                    pendingPlain = Intent.createChooser(pick, vid ? "Video" : "Foto");
                    requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMFILE);
                    return true;
                }
                try { startActivityForResult(chooser, REQ_FILE); }
                catch (Exception e) { fileCb = null; cb.onReceiveValue(null); return false; }
                return true;
            }
        });
        setContentView(wv);
        if (b != null) wv.restoreState(b);
        else wv.loadUrl(URL);
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
    }

    boolean online() {
        try {
            ConnectivityManager cm = getSystemService(ConnectivityManager.class);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) { return true; }
    }

    @Override
    protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); wv.saveState(o); }

    @Override
    protected void onResume() {
        super.onResume();
        Alarms.clearShown(this);
        if (wv != null) wv.evaluateJavascript("window.lvNotif&&lvNotif()", null);
    }

    @Override
    public void onBackPressed() {
        wv.evaluateJavascript("window.lvBack?String(lvBack()):'false'", v -> {
            if (v == null || !v.contains("true")) moveTaskToBack(true);
        });
    }

    @Override
    public void onRequestPermissionsResult(int rc, String[] p, int[] g) {
        if (rc == REQ_CAM && pendingPerm != null) {
            ArrayList<String> ok = new ArrayList<>();
            for (String r : pendingPerm.getResources()) {
                if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) ok.add(r);
                if (PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) ok.add(r);
            }
            if (ok.isEmpty()) pendingPerm.deny(); else pendingPerm.grant(ok.toArray(new String[0]));
            pendingPerm = null;
            return;
        }
        if (rc == REQ_CAMFILE && pendingChooser != null) {
            Intent it = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED ? pendingChooser : pendingPlain;
            pendingChooser = null; pendingPlain = null;
            try { startActivityForResult(it, REQ_FILE); }
            catch (Exception e) { if (fileCb != null) { fileCb.onReceiveValue(null); fileCb = null; } }
            return;
        }
        if (wv != null) wv.evaluateJavascript("window.lvNotif&&lvNotif()", null);
    }

    @Override
    protected void onActivityResult(int rc, int res, Intent data) {
        if (rc != REQ_FILE || fileCb == null) { super.onActivityResult(rc, res, data); return; }
        Uri[] out = null;
        if (res == RESULT_OK) {
            ArrayList<Uri> l = new ArrayList<>();
            if (data != null && data.getClipData() != null) {
                ClipData c = data.getClipData();
                for (int i = 0; i < c.getItemCount(); i++) l.add(c.getItemAt(i).getUri());
            } else if (data != null && data.getData() != null) l.add(data.getData());
            else if (photoUri != null) l.add(photoUri);
            if (!l.isEmpty()) out = l.toArray(new Uri[0]);
        }
        fileCb.onReceiveValue(out);
        fileCb = null;
    }

    class Bridge {
        @JavascriptInterface
        public void setAlarms(String json) { Alarms.set(MainActivity.this, json); }

        @JavascriptInterface
        public boolean notifOk() {
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false;
            return getSystemService(android.app.NotificationManager.class).areNotificationsEnabled();
        }

        @JavascriptInterface
        public void askNotif() {
            runOnUiThread(() -> {
                if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        && shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)) {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
                    return;
                }
                Intent i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
                i.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
                try { startActivity(i); } catch (Exception e) { }
            });
        }

        @JavascriptInterface
        public void keepAwake(boolean on) {
            runOnUiThread(() -> {
                if (on) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            });
        }

        @JavascriptInterface
        public boolean saveFile(String name, String mime, String content) {
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, name);
                v.put(MediaStore.Downloads.MIME_TYPE, mime);
                Uri u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (u == null) return false;
                try (OutputStream os = getContentResolver().openOutputStream(u)) {
                    os.write(content.getBytes(StandardCharsets.UTF_8));
                }
                if (mime.startsWith("text/calendar")) {
                    Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    try { startActivity(i); } catch (Exception e) { }
                }
                return true;
            } catch (Exception e) { return false; }
        }

        @JavascriptInterface
        public String version() { return "1"; }
    }
}
