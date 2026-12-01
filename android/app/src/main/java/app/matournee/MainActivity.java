package app.matournee;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.cardemulation.CardEmulation;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.os.Build;
import android.os.Bundle;
import android.os.Vibrator;
import android.util.Base64;
import android.view.View;
import android.webkit.*;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.Charset;
import java.io.File;
import java.net.HttpURLConnection;
import android.app.AlertDialog;
import android.app.DownloadManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.IntentFilter;
import android.provider.Settings;
import androidx.core.content.FileProvider;

public class MainActivity extends Activity {
    static final String URL = "https://neveris-san.github.io/Mes-apps/ma-tournee.html";
    WebView web;
    ValueCallback<Uri[]> fileCb;
    GeolocationPermissions.Callback geoCb; String geoOrigin;
    NfcAdapter nfc;
    boolean emulating = false;

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        nfc = NfcAdapter.getDefaultAdapter(this);
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true); s.setDatabaseEnabled(true);
        s.setGeolocationEnabled(true); s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(true); s.setLoadWithOverviewMode(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setUserAgentString(s.getUserAgentString() + " MaTourneeApp/1.0");
        CookieManager.getInstance().setAcceptCookie(true);
        web.addJavascriptInterface(new Bridge(), "AndroidNfc");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl(); String sc = u.getScheme() == null ? "" : u.getScheme();
                if (sc.equals("https") && "neveris-san.github.io".equals(u.getHost())) return false;
                if (sc.equals("file") || sc.equals("about") || sc.equals("blob") || sc.equals("data")) return false;
                try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                return true;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && v.getUrl() != null && v.getUrl().startsWith("http"))
                    v.loadUrl("file:///android_asset/ma-tournee.html");   // secours hors-ligne
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String o, GeolocationPermissions.Callback cb) {
                if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) { cb.invoke(o, true, false); return; }
                geoCb = cb; geoOrigin = o;
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, 7);
            }
            @Override public boolean onShowFileChooser(WebView w, ValueCallback<Uri[]> cb, FileChooserParams p) {
                if (fileCb != null) fileCb.onReceiveValue(null);
                fileCb = cb;
                try { startActivityForResult(p.createIntent(), 9); } catch (Exception e) { fileCb = null; return false; }
                return true;
            }
        });
        web.setDownloadListener((u, ua, cd, mt, l) -> { try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(u))); } catch (Exception e) { } });
        if (b != null) web.restoreState(b); else web.loadUrl(URL);
        checkUpdate();
    }


    static final String VERSION_URL = "https://neveris-san.github.io/Mes-apps/apk/version.json";
    long dlId = -1;

    void checkUpdate() { checkUpdate(false); }

    void checkUpdate(boolean manual) {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new java.net.URL(VERSION_URL + "?cb=" + System.currentTimeMillis()).openConnection();
                c.setConnectTimeout(8000); c.setReadTimeout(8000); c.setUseCaches(false);
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(c.getInputStream()));
                StringBuilder sb = new StringBuilder(); String l; while ((l = r.readLine()) != null) sb.append(l);
                JSONObject j = new JSONObject(sb.toString());
                long cur = Build.VERSION.SDK_INT >= 28 ? getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode() : getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                if (j.getLong("versionCode") > cur) {
                    final String url = j.getString("url"), note = j.optString("note", "");
                    runOnUiThread(() -> new AlertDialog.Builder(MainActivity.this)
                        .setTitle("Nouvelle version de l'application")
                        .setMessage("Une mise à jour est disponible." + (note.isEmpty() ? "" : "\n\n" + note))
                        .setPositiveButton("Mettre à jour", (d, w) -> downloadApk(url))
                        .setNegativeButton("Plus tard", null).show());
                } else if (manual) runOnUiThread(() -> android.widget.Toast.makeText(MainActivity.this, "Application Android à jour (v" + cur + ")", android.widget.Toast.LENGTH_SHORT).show());
            } catch (Exception e) { }
        }).start();
    }

    void downloadApk(String url) {
        try {
            if (Build.VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                android.widget.Toast.makeText(this, "Autorise d'abord l'installation depuis cette application, puis relance la mise à jour.", android.widget.Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
                return;
            }
            File f = new File(getExternalFilesDir(null), "MaTournee-update.apk"); if (f.exists()) f.delete();
            DownloadManager dm = (DownloadManager) getSystemService(DOWNLOAD_SERVICE);
            DownloadManager.Request rq = new DownloadManager.Request(Uri.parse(url)).setTitle("Ma Tournée – mise à jour")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setDestinationUri(Uri.fromFile(f));
            dlId = dm.enqueue(rq);
            android.widget.Toast.makeText(this, "Téléchargement de la mise à jour…", android.widget.Toast.LENGTH_SHORT).show();
            BroadcastReceiver rc = new BroadcastReceiver() {
                @Override public void onReceive(Context ctx, Intent i) {
                    if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != dlId) return;
                    try { unregisterReceiver(this); } catch (Exception e) { }
                    try {
                        Uri u = FileProvider.getUriForFile(MainActivity.this, getPackageName() + ".fp", f);
                        Intent in = new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                        startActivity(in);
                    } catch (Exception e) { android.widget.Toast.makeText(MainActivity.this, "Installation impossible : " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show(); }
                }
            };
            IntentFilter flt = new IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(rc, flt, Context.RECEIVER_EXPORTED); else registerReceiver(rc, flt);
        } catch (Exception e) { android.widget.Toast.makeText(this, "Mise à jour impossible : " + e.getMessage(), android.widget.Toast.LENGTH_LONG).show(); }
    }

    @Override protected void onSaveInstanceState(Bundle o) { super.onSaveInstanceState(o); web.saveState(o); }

    @Override public void onRequestPermissionsResult(int c, String[] p, int[] r) {
        if (c == 7 && geoCb != null) { geoCb.invoke(geoOrigin, r.length > 0 && r[0] == PackageManager.PERMISSION_GRANTED, false); geoCb = null; }
    }

    @Override protected void onActivityResult(int rq, int rs, Intent d) {
        if (rq == 9 && fileCb != null) { fileCb.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(rs, d)); fileCb = null; }
    }

    @Override public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }

    @Override protected void onResume() { super.onResume(); web.onResume(); prefer(true); }
    @Override protected void onPause() { prefer(false); web.onPause(); stopReader(); super.onPause(); }

    void prefer(boolean on) {
        try {
            if (nfc == null || !getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)) return;
            CardEmulation ce = CardEmulation.getInstance(nfc);
            ComponentName cn = new ComponentName(this, TagEmulatorService.class);
            if (on && emulating) ce.setPreferredService(this, cn); else ce.unsetPreferredService(this);
        } catch (Exception e) { }
    }

    void js(String code) { runOnUiThread(() -> web.evaluateJavascript(code, null)); }
    void buzz() { try { ((Vibrator) getSystemService(VIBRATOR_SERVICE)).vibrate(120); } catch (Exception e) { } }

    void stopReader() { try { if (nfc != null) nfc.disableReaderMode(this); } catch (Exception e) { } }

    static String b64(byte[] x) { return Base64.encodeToString(x == null ? new byte[0] : x, Base64.NO_WRAP); }
    static byte[] unb64(String s) { return Base64.decode(s == null ? "" : s, Base64.DEFAULT); }

    JSONObject recToJson(NdefRecord r) throws Exception {
        JSONObject o = new JSONObject();
        o.put("raw", new JSONObject().put("tnf", (int) r.getTnf()).put("type", b64(r.getType())).put("id", b64(r.getId())).put("payload", b64(r.getPayload())));
        byte[] pl = r.getPayload();
        if (r.getTnf() == NdefRecord.TNF_WELL_KNOWN && java.util.Arrays.equals(r.getType(), NdefRecord.RTD_TEXT) && pl.length > 0) {
            int ll = pl[0] & 0x3F; boolean u16 = (pl[0] & 0x80) != 0;
            o.put("t", "text").put("lang", new String(pl, 1, ll, "US-ASCII")).put("v", new String(pl, 1 + ll, pl.length - 1 - ll, Charset.forName(u16 ? "UTF-16" : "UTF-8")));
        } else if (r.getTnf() == NdefRecord.TNF_WELL_KNOWN && java.util.Arrays.equals(r.getType(), NdefRecord.RTD_URI)) {
            Uri u = r.toUri(); o.put("t", "url").put("v", u == null ? "" : u.toString());
        } else if (r.getTnf() == NdefRecord.TNF_MIME_MEDIA) {
            o.put("t", "mime").put("mt", r.toMimeType()).put("b64", b64(pl));
        } else o.put("t", "raw").put("rt", "tnf" + r.getTnf());
        return o;
    }

    NdefRecord jsonToRec(JSONObject o) throws Exception {
        if (o.has("raw")) {
            JSONObject w = o.getJSONObject("raw");
            return new NdefRecord((short) w.getInt("tnf"), unb64(w.optString("type")), unb64(w.optString("id")), unb64(w.optString("payload")));
        }
        String t = o.optString("t");
        if (t.equals("text")) return NdefRecord.createTextRecord(o.optString("lang", "fr"), o.optString("v"));
        if (t.equals("url")) return NdefRecord.createUri(o.optString("v"));
        if (t.equals("mime")) return NdefRecord.createMime(o.optString("mt"), unb64(o.optString("b64")));
        throw new Exception("contenu non copiable");
    }

    NdefMessage build(String json) throws Exception {
        JSONArray a = new JSONArray(json); NdefRecord[] rs = new NdefRecord[a.length()];
        for (int i = 0; i < rs.length; i++) rs[i] = jsonToRec(a.getJSONObject(i));
        if (rs.length == 0) throw new Exception("rien à écrire");
        return new NdefMessage(rs);
    }

    class Bridge {
        @JavascriptInterface public void checkUpdate() { MainActivity.this.checkUpdate(true); }
        @JavascriptInterface public boolean available() { return nfc != null; }
        @JavascriptInterface public boolean enabled() { return nfc != null && nfc.isEnabled(); }
        @JavascriptInterface public boolean canEmulate() { return nfc != null && getPackageManager().hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION); }
        @JavascriptInterface public boolean isEmulating() { return emulating; }

        @JavascriptInterface public void startRead() {
            if (nfc == null || !nfc.isEnabled()) { js("window.__nfcNative&&__nfcNative.onError('NFC désactivé : active-le dans les réglages du téléphone.')"); return; }
            runOnUiThread(() -> nfc.enableReaderMode(MainActivity.this, tag -> {
                try {
                    Ndef n = Ndef.get(tag); JSONArray recs = new JSONArray(); String err = null;
                    if (n != null) {
                        n.connect(); NdefMessage m = n.getNdefMessage(); n.close();
                        if (m != null) for (NdefRecord r : m.getRecords()) recs.put(recToJson(r));
                    } else err = "Cette puce ne contient pas de données au format NDEF (type : " + java.util.Arrays.toString(tag.getTechList()).replaceAll("android.nfc.tech.", "") + ")";
                    StringBuilder sn = new StringBuilder(); for (byte x : tag.getId()) sn.append(String.format("%02X:", x));
                    if (sn.length() > 0) sn.setLength(sn.length() - 1);
                    StringBuilder tc = new StringBuilder(); for (String t : tag.getTechList()) tc.append(t.substring(t.lastIndexOf('.') + 1)).append(" ");
                    JSONObject o = new JSONObject().put("serial", sn.toString()).put("records", recs).put("techs", tc.toString().trim()).put("err", err == null ? "" : err);
                    buzz(); stopReader(); js("window.__nfcNative&&__nfcNative.onRead(" + o + ")");
                } catch (Exception e) { js("window.__nfcNative&&__nfcNative.onError(" + JSONObject.quote("Lecture impossible : " + e.getMessage()) + ")"); }
            }, NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V, null));
        }

        @JavascriptInterface public void startWrite(String json) {
            if (nfc == null || !nfc.isEnabled()) { js("window.__nfcNative&&__nfcNative.onError('NFC désactivé.')"); return; }
            final NdefMessage msg;
            try { msg = build(json); } catch (Exception e) { js("window.__nfcNative&&__nfcNative.onError(" + JSONObject.quote("Rien d'écrivable : " + e.getMessage()) + ")"); return; }
            runOnUiThread(() -> nfc.enableReaderMode(MainActivity.this, tag -> {
                String res; boolean ok = false;
                try {
                    Ndef n = Ndef.get(tag);
                    if (n != null) {
                        n.connect();
                        if (!n.isWritable()) res = "Puce verrouillée (lecture seule).";
                        else if (n.getMaxSize() < msg.toByteArray().length) res = "Puce trop petite (" + n.getMaxSize() + " octets max).";
                        else { n.writeNdefMessage(msg); ok = true; res = "Puce écrite ✔"; }
                        n.close();
                    } else {
                        NdefFormatable f = NdefFormatable.get(tag);
                        if (f == null) res = "Puce non compatible NDEF.";
                        else { f.connect(); f.format(msg); f.close(); ok = true; res = "Puce formatée et écrite ✔"; }
                    }
                } catch (Exception e) { res = "Écriture impossible : " + e.getMessage(); }
                if (ok) { buzz(); stopReader(); }
                js("window.__nfcNative&&__nfcNative.onWrite(" + ok + "," + JSONObject.quote(res) + ")");
            }, NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V, null));
        }

        @JavascriptInterface public void stop() { runOnUiThread(MainActivity.this::stopReader); }

        @JavascriptInterface public void startEmulate(String json) {
            try {
                NdefMessage m = build(json); TagEmulatorService.set(m.toByteArray()); emulating = true;
                runOnUiThread(() -> prefer(true));
                js("window.__nfcNative&&__nfcNative.onEmulate(true,'')");
            } catch (Exception e) { js("window.__nfcNative&&__nfcNative.onEmulate(false," + JSONObject.quote("Impossible : " + e.getMessage()) + ")"); }
        }

        @JavascriptInterface public void stopEmulate() {
            TagEmulatorService.set(null); emulating = false; runOnUiThread(() -> prefer(false));
            js("window.__nfcNative&&__nfcNative.onEmulate(false,'')");
        }
    }
}
