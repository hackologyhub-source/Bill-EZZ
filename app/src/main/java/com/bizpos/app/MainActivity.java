package com.bizpos.app;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.annotation.SuppressLint;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintManager;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.webkit.WebViewAssetLoader;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.util.Locale;
import java.util.UUID;

/**
 * Billezz Pro: hosts the POS web app (assets/www) in a WebView.
 * The page is served from https://appassets.androidplatform.net/ so its data (localStorage) stays put between runs.
 */
public class MainActivity extends AppCompatActivity {

    private static final String HOST = "appassets.androidplatform.net";
    private static final String START_URL = "https://" + HOST + "/assets/www/index.html";

    private WebView web;
    private WebViewAssetLoader assetLoader;

    private ValueCallback<Uri[]> fileCallback;
    private PermissionRequest pendingPermission;
    private ActivityResultLauncher<Intent> fileLauncher;
    private ActivityResultLauncher<String> cameraLauncher;
    private ActivityResultLauncher<Intent> contactLauncher;
    private ActivityResultLauncher<String[]> btLauncher;
    private ActivityResultLauncher<String> notifLauncher;
    private static final UUID SPP = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        fileLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (fileCallback == null) return;
            Uri[] uris = null;
            try {
                uris = WebChromeClient.FileChooserParams.parseResult(result.getResultCode(), result.getData());
            } catch (Exception ignored) {
            }
            fileCallback.onReceiveValue(uris);
            fileCallback = null;
        });

        cameraLauncher = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
            PermissionRequest req = pendingPermission;
            pendingPermission = null;
            if (req == null) return;
            if (granted) {
                req.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
            } else {
                req.deny();
            }
        });

        notifLauncher = registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> { });

        btLauncher = registerForActivityResult(new ActivityResultContracts.RequestMultiplePermissions(), results -> {
            if (!btAllowed()) toast("Bluetooth permission denied. Allow Nearby devices in app settings to print.");
            else toast("Bluetooth allowed. Tap print again.");
        });

        contactLauncher = registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
            if (result.getResultCode() != RESULT_OK || result.getData() == null || result.getData().getData() == null) return;
            String cname = "", cnum = "";
            try (Cursor cur = getContentResolver().query(result.getData().getData(),
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                    null, null, null)) {
                if (cur != null && cur.moveToFirst()) {
                    cname = cur.getString(0);
                    cnum = cur.getString(1);
                }
            } catch (Exception ignored) {
            }
            final String js = "window.__onContact&&window.__onContact(" + JSONObject.quote(cname == null ? "" : cname)
                    + "," + JSONObject.quote(cnum == null ? "" : cnum) + ")";
            web.evaluateJavascript(js, null);
        });

        assetLoader = new WebViewAssetLoader.Builder()
                .setDomain(HOST)
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this))
                .build();

        web = new WebView(this);
        web.setBackgroundColor(Color.TRANSPARENT);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        // lets the app reach a sync hub on the shop network (http://192.168.x.x:8787)
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        s.setAllowContentAccess(true);
        s.setTextZoom(100);
        s.setSupportZoom(false);

        web.addJavascriptInterface(new NativeBridge(), "BizNative");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                WebResourceResponse r = assetLoader.shouldInterceptRequest(request.getUrl());
                if (r != null) {
                    String mt = r.getMimeType();
                    if (mt != null && (mt.startsWith("text/") || mt.contains("javascript")
                            || mt.contains("json") || mt.contains("xml"))) {
                        r.setEncoding("utf-8");   // the Naira sign and other symbols need UTF-8
                    }
                }
                return r;
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri u = request.getUrl();
                if (HOST.equals(u.getHost())) return false;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, u));
                } catch (ActivityNotFoundException e) {
                    toast("No app found to open this link");
                }
                return true;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> {
                    boolean wantsCamera = false;
                    for (String r : request.getResources()) {
                        if (PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r)) wantsCamera = true;
                    }
                    if (!wantsCamera) {
                        request.deny();
                        return;
                    }
                    if (ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.CAMERA)
                            == PackageManager.PERMISSION_GRANTED) {
                        request.grant(new String[]{PermissionRequest.RESOURCE_VIDEO_CAPTURE});
                    } else {
                        if (pendingPermission != null) pendingPermission.deny();
                        pendingPermission = request;
                        cameraLauncher.launch(Manifest.permission.CAMERA);
                    }
                });
            }

            @Override
            public boolean onShowFileChooser(WebView view, ValueCallback<Uri[]> callback,
                                             FileChooserParams params) {
                if (fileCallback != null) fileCallback.onReceiveValue(null);
                fileCallback = callback;
                try {
                    fileLauncher.launch(params.createIntent());
                } catch (Exception e) {
                    fileCallback = null;
                    toast("Cannot open the file picker");
                    return false;
                }
                return true;
            }
        });

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (web.canGoBack()) {
                    web.goBack();
                } else {
                    setEnabled(false);
                    getOnBackPressedDispatcher().onBackPressed();
                }
            }
        });

        // this tablet was hosting the hub last time: bring it back up
        if (HubService.flag(this).exists()) HubService.start(this);

        if (savedInstanceState != null) {
            web.restoreState(savedInstanceState);
        } else {
            web.loadUrl(START_URL);
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (web != null) web.saveState(outState);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (web != null) web.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (web != null) web.onResume();
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.removeJavascriptInterface("BizNative");
            web.destroy();
        }
        super.onDestroy();
    }

    private boolean btAllowed() {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.S
                || (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED);
    }

    private void askBt() {
        runOnUiThread(() -> btLauncher.launch(new String[]{
                Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN}));
    }

    private void toast(final String msg) {
        runOnUiThread(() -> Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show());
    }

    private static String mimeFor(String name, String given) {
        String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (n.endsWith(".xlsx")) return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
        if (n.endsWith(".csv")) return "text/csv";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".pdf")) return "application/pdf";
        if (n.endsWith(".txt")) return "text/plain";
        return (given == null || given.isEmpty()) ? "application/octet-stream" : given;
    }

    private static String safeName(String name) {
        String n = (name == null || name.trim().isEmpty()) ? "billezz-pro-file" : name.trim();
        return n.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    /** Writes a copy into the app cache so the share sheet can read it through the FileProvider. */
    private Uri writeToCacheForSharing(String name, byte[] data) throws Exception {
        File dir = new File(getCacheDir(), "shared");
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("cache dir");
        File f = new File(dir, name);
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(data);
        }
        return FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", f);
    }

    /** Saves into Documents/Billezz Pro (Android 10+) or the app's own Documents folder (older Android). */
    private String saveToDocuments(String name, String mime, byte[] data) throws Exception {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
            v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
            v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/Billezz Pro");
            Uri uri = getContentResolver().insert(MediaStore.Files.getContentUri("external"), v);
            if (uri == null) throw new IllegalStateException("insert failed");
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("open failed");
                out.write(data);
            }
            return "Documents/Billezz Pro";
        }
        File dir = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS);
        if (dir == null) dir = getFilesDir();
        if (!dir.exists() && !dir.mkdirs()) throw new IllegalStateException("docs dir");
        try (FileOutputStream out = new FileOutputStream(new File(dir, name))) {
            out.write(data);
        }
        return dir.getAbsolutePath();
    }

    private void openShareSheet(String title, String mime, Uri uri) {
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType(mime);
        send.putExtra(Intent.EXTRA_STREAM, uri);
        send.putExtra(Intent.EXTRA_SUBJECT, title);
        send.setClipData(ClipData.newRawUri("", uri));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, "Share"));
    }

    /** Methods the web page calls as window.BizNative.xxx(...) */
    public class NativeBridge {

        @JavascriptInterface
        public void scanBarcode() {
            runOnUiThread(() -> {
                try {
                    com.google.mlkit.vision.codescanner.GmsBarcodeScanner sc =
                            com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(MainActivity.this);
                    sc.startScan()
                            .addOnSuccessListener(b -> {
                                String v = b.getRawValue();
                                web.evaluateJavascript("window.__bcRes&&window.__bcRes(" + JSONObject.quote(v == null ? "" : v) + ")", null);
                            })
                            .addOnCanceledListener(() -> web.evaluateJavascript("window.__bcRes&&window.__bcRes('')", null))
                            .addOnFailureListener(e -> web.evaluateJavascript("window.__bcErr&&window.__bcErr(" + JSONObject.quote(String.valueOf(e.getMessage())) + ")", null));
                } catch (Throwable t) {
                    web.evaluateJavascript("window.__bcErr&&window.__bcErr('Scanner not available on this phone')", null);
                }
            });
        }

        @JavascriptInterface
        public String deviceSeed() {
            try {
                String id = android.provider.Settings.Secure.getString(getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
                return id == null ? "" : id;
            } catch (Exception e) { return ""; }
        }

        @JavascriptInterface
        public void saveFile(String name, String mime, String base64) {
            try {
                String n = safeName(name);
                String m = mimeFor(n, mime);
                byte[] data = Base64.decode(base64, Base64.DEFAULT);
                String where = saveToDocuments(n, m, data);
                final Uri uri = writeToCacheForSharing(n, data);
                toast("Saved " + n + " in " + where);
                final String fm = m, fn = n;
                runOnUiThread(() -> {
                    try {
                        openShareSheet(fn, fm, uri);
                    } catch (Exception ignored) {
                    }
                });
            } catch (Exception e) {
                toast("Could not save " + name);
            }
        }

        @JavascriptInterface
        public void shareFile(String name, String mime, String base64, String title) {
            try {
                String n = safeName(name);
                final String m = mimeFor(n, mime);
                final Uri uri = writeToCacheForSharing(n, Base64.decode(base64, Base64.DEFAULT));
                final String t = (title == null || title.isEmpty()) ? n : title;
                runOnUiThread(() -> {
                    try {
                        openShareSheet(t, m, uri);
                    } catch (Exception e) {
                        toast("Could not open the share sheet");
                    }
                });
            } catch (Exception e) {
                toast("Could not share " + name);
            }
        }

        /** Paired Bluetooth devices as JSON: {"devices":[{"name","address"}]} | {"perm":false} | {"error":"..."} */
        @JavascriptInterface
        @SuppressLint("MissingPermission")
        public String btPaired() {
            try {
                if (!btAllowed()) { askBt(); return "{\"perm\":false}"; }
                BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
                if (ad == null) return "{\"error\":\"This device has no Bluetooth\"}";
                if (!ad.isEnabled()) return "{\"error\":\"Bluetooth is switched off. Turn it on first.\"}";
                JSONArray arr = new JSONArray();
                for (BluetoothDevice d : ad.getBondedDevices()) {
                    JSONObject o = new JSONObject();
                    o.put("name", d.getName() == null ? d.getAddress() : d.getName());
                    o.put("address", d.getAddress());
                    arr.put(o);
                }
                return new JSONObject().put("devices", arr).toString();
            } catch (Exception e) {
                return "{\"error\":" + JSONObject.quote(String.valueOf(e.getMessage())) + "}";
            }
        }

        /** Sends raw ESC/POS bytes (base64) to a paired printer over Bluetooth SPP, then reports back to the page. */
        @JavascriptInterface
        @SuppressLint("MissingPermission")
        public void btPrint(final String reqId, final String address, final String b64) {
            new Thread(() -> {
                String err = null;
                BluetoothSocket sock = null;
                try {
                    if (!btAllowed()) { askBt(); throw new Exception("Allow the Nearby devices permission, then print again"); }
                    BluetoothAdapter ad = BluetoothAdapter.getDefaultAdapter();
                    if (ad == null || !ad.isEnabled()) throw new Exception("Bluetooth is switched off");
                    try { ad.cancelDiscovery(); } catch (SecurityException ignored) { }
                    BluetoothDevice dev = ad.getRemoteDevice(address);
                    byte[] data = Base64.decode(b64, Base64.DEFAULT);
                    try {
                        sock = dev.createRfcommSocketToServiceRecord(SPP);
                        sock.connect();
                    } catch (Exception first) {
                        try { if (sock != null) sock.close(); } catch (Exception ignored) { }
                        sock = (BluetoothSocket) dev.getClass().getMethod("createRfcommSocket", int.class).invoke(dev, 1);
                        sock.connect();
                    }
                    OutputStream out = sock.getOutputStream();
                    for (int i = 0; i < data.length; i += 512) {
                        out.write(data, i, Math.min(512, data.length - i));
                        out.flush();
                        Thread.sleep(25);
                    }
                    Thread.sleep(500);   // let the printer finish before the link closes
                } catch (Exception e) {
                    err = (e.getMessage() == null) ? e.toString() : e.getMessage();
                } finally {
                    try { if (sock != null) sock.close(); } catch (Exception ignored) { }
                }
                final String fe = err;
                runOnUiThread(() -> web.evaluateJavascript("window.__btRes&&window.__btRes("
                        + JSONObject.quote(reqId) + "," + (fe == null) + "," + JSONObject.quote(fe == null ? "" : fe) + ")", null));
            }).start();
        }

        /** Silent daily backup into Documents/Billezz Pro (no share sheet). */
        @JavascriptInterface
        public boolean autoBackup(String name, String base64) {
            try {
                String n = safeName(name);
                byte[] data = Base64.decode(base64, Base64.DEFAULT);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    try {
                        MainActivity.this.getContentResolver().delete(MediaStore.Files.getContentUri("external"),
                                MediaStore.MediaColumns.DISPLAY_NAME + "=? AND " + MediaStore.MediaColumns.RELATIVE_PATH + " LIKE ?",
                                new String[]{n, Environment.DIRECTORY_DOCUMENTS + "/Billezz Pro%"});
                    } catch (Exception ignored) { }
                }
                saveToDocuments(n, "application/json", data);
                return true;
            } catch (Exception e) {
                return false;
            }
        }

        /** Low-stock phone notification, called from the web app after a sale. */
        @JavascriptInterface
        public void lowStockAlert(String title, String text) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    runOnUiThread(() -> notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS));
                    return;
                }
                android.app.NotificationManager nm = (android.app.NotificationManager) MainActivity.this.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    nm.createNotificationChannel(new android.app.NotificationChannel("lowstock", "Low stock alerts", android.app.NotificationManager.IMPORTANCE_DEFAULT));
                }
                android.app.PendingIntent pi = android.app.PendingIntent.getActivity(MainActivity.this, 0,
                        new Intent(MainActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                        android.app.PendingIntent.FLAG_IMMUTABLE);
                android.app.Notification.Builder b = (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                        ? new android.app.Notification.Builder(MainActivity.this, "lowstock")
                        : new android.app.Notification.Builder(MainActivity.this);
                b.setSmallIcon(MainActivity.this.getApplicationInfo().icon)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setStyle(new android.app.Notification.BigTextStyle().bigText(text))
                        .setContentIntent(pi)
                        .setAutoCancel(true);
                nm.notify((int) (System.currentTimeMillis() % 100000), b.build());
            } catch (Exception ignored) { }
        }

        /** Start hosting the sync hub on this tablet. Returns {"ok":true,"urls":[...]} or {"ok":false,"error":"..."} */
        @JavascriptInterface
        public String hubHost() {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                        && ContextCompat.checkSelfPermission(MainActivity.this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                    runOnUiThread(() -> notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS));
                }
                String e = HubService.start(MainActivity.this);
                if (e != null) return new JSONObject().put("ok", false).put("error", e).toString();
                return new JSONObject().put("ok", true).put("urls", new JSONArray(HubServer.lanUrls())).toString();
            } catch (Exception e) {
                return "{\"ok\":false,\"error\":\"Could not start the hub\"}";
            }
        }

        @JavascriptInterface
        public String hubStatus() {
            try {
                return new JSONObject().put("running", HubService.isRunning()).put("urls", new JSONArray(HubServer.lanUrls())).toString();
            } catch (Exception e) {
                return "{\"running\":false}";
            }
        }

        @JavascriptInterface
        public void hubStop() {
            HubService.stop(MainActivity.this);
        }

        @JavascriptInterface
        public void btSettings() {
            runOnUiThread(() -> {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
                } catch (Exception e) {
                    toast("Open Bluetooth settings from your phone settings");
                }
            });
        }

        @JavascriptInterface
        public void pickContact() {
            runOnUiThread(() -> {
                try {
                    contactLauncher.launch(new Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI));
                } catch (Exception e) {
                    toast("No contacts app found");
                }
            });
        }

        @JavascriptInterface
        public void print() {
            runOnUiThread(() -> {
                try {
                    PrintManager pm = (PrintManager) getSystemService(Context.PRINT_SERVICE);
                    PrintDocumentAdapter adapter = web.createPrintDocumentAdapter("Billezz Pro");
                    pm.print("Billezz Pro receipt", adapter, new PrintAttributes.Builder().build());
                } catch (Exception e) {
                    toast("Printing is not available on this device");
                }
            });
        }

        @JavascriptInterface
        public void shareText(final String title, final String text) {
            runOnUiThread(() -> {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("text/plain");
                    send.putExtra(Intent.EXTRA_SUBJECT, title);
                    send.putExtra(Intent.EXTRA_TEXT, text);
                    startActivity(Intent.createChooser(send, "Share"));
                } catch (Exception e) {
                    toast("Could not open the share sheet");
                }
            });
        }
    }
}
