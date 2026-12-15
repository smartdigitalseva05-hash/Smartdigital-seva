package in.jansahayak.guide;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.Toast;
import android.util.Base64;

import androidx.webkit.WebViewAssetLoader;
import androidx.webkit.WebViewClientCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

public final class MainActivity extends Activity {
    private static final String APP_HOST = "appassets.androidplatform.net";
    private static final String RELEASE_BASE = "https://github.com/smartdigitalseva05-hash/Smartdigital-seva/releases/download/jan-sahayak-content-latest/";
    private static final String PREFS = "jan_sahayak_updates";
    // Pinned RSA-3072 public key; matching private key is stored only as a GitHub Actions secret.
    private static final String UPDATE_PUBLIC_KEY_DER_BASE64 = "MIIBojANBgkqhkiG9w0BAQEFAAOCAY8AMIIBigKCAYEAz1COJqKmhE57aCrPEbntoEVDmjzf7n8eozYn1Rbdfh84JWMK43j9+XryZhp0oM1mF9m+/62uazh6oV76l8hoZBRWYUr6VIBMwYnbwV6YCOF+C0jXg73aB/ZZnItgUu5qAU1tTNpqzlmVGE9Q7vzG445s3oQ7LuMYGnydPLYKRhvvFXd5vD3MkX8NC8BqkIOAYDSKKDJPh7Ad5rjaboOPDo71Zi2W5KQtqcPvTnUupPOd1QEHqNCgMgr+mF+asFjmN62GtJWsoDGInj4A8dG+2EKBRIttTJkbrxcvGtE9ypt+bjLrfrco3XPtw1DCCoVc/0jauRu0pQA8h7KC4iuuBFDZ8LuLvbwq0iFIDzBFYJJY4TEGLN06g/uPd34zAGKm1Z8VDD+ObE8/YRl3icIweRyzjanSyb88ff4gRKNoXdIKSkVrvhOWmuYwio/IXYok+fRO7OifusP3lvVcGnVCBtUz/UaulaSt6PAmw/Cl+/Me11ivRKJZHMXRESDxFOzFAgMBAAE=";
    private static final String VERSION_KEY = "content_version";
    private static final long CHECK_INTERVAL_MS = 15L * 60L * 1000L;
    private static final int MAX_MANIFEST_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ARCHIVE_BYTES = 25 * 1024 * 1024;
    private static final long MAX_EXTRACTED_BYTES = 45L * 1024L * 1024L;

    private WebView webView;
    private ProgressBar progressBar;
    private File updatesDirectory;
    private final ExecutorService updateExecutor = Executors.newSingleThreadExecutor();
    private boolean updateCheckRunning = false;
    private long lastUpdateCheckAt = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(Color.rgb(16, 46, 76));
        getWindow().setNavigationBarColor(Color.rgb(16, 46, 76));
        updatesDirectory = new File(getFilesDir(), "jan-sahayak-updates");

        FrameLayout root = new FrameLayout(this);
        webView = new WebView(this);
        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        root.addView(webView, new FrameLayout.LayoutParams(-1, -1));
        root.addView(progressBar, new FrameLayout.LayoutParams(-1, 5));
        setContentView(root);

        WebViewAssetLoader.PathHandler updateAwareAssets = path -> {
            if (path == null || path.startsWith("/") || path.contains("..") || path.indexOf((char) 92) >= 0) {
                return null;
            }
            String relative = path.startsWith("www/") ? path.substring(4) : path;
            File updatedFile = new File(updatesDirectory, relative);
            try {
                String rootPath = updatesDirectory.getCanonicalPath() + File.separator;
                if (updatedFile.isFile() && updatedFile.getCanonicalPath().startsWith(rootPath)) {
                    return new WebResourceResponse(mimeType(relative), "UTF-8", new FileInputStream(updatedFile));
                }
            } catch (IOException ignored) { }
            try {
                return new WebResourceResponse(mimeType(path), "UTF-8", getAssets().open(path));
            } catch (IOException missingBundledAsset) {
                return null;
            }
        };

        WebViewAssetLoader loader = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", updateAwareAssets)
                .build();

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(false);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);
        settings.setSupportMultipleWindows(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setMediaPlaybackRequiresUserGesture(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, false);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int value) {
                progressBar.setProgress(value);
                progressBar.setVisibility(value >= 100 ? android.view.View.GONE : android.view.View.VISIBLE);
            }
        });
        webView.setWebViewClient(new WebViewClientCompat() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return loader.shouldInterceptRequest(request.getUrl());
            }
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase();
                String host = uri.getHost() == null ? "" : uri.getHost();
                if ("https".equals(scheme) && APP_HOST.equalsIgnoreCase(host)) return false;
                if ("https".equals(scheme) || "http".equals(scheme) || "tel".equals(scheme) || "mailto".equals(scheme)) {
                    try {
                        Intent intent = "tel".equals(scheme) ? new Intent(Intent.ACTION_DIAL, uri) : new Intent(Intent.ACTION_VIEW, uri);
                        startActivity(intent);
                    } catch (Exception ignored) { }
                }
                return true;
            }
        });

        String startUrl = "https://" + APP_HOST + "/assets/www/index.html";
        if (savedInstanceState == null) webView.loadUrl(startUrl);
        else {
            webView.restoreState(savedInstanceState);
            if (webView.getUrl() == null) webView.loadUrl(startUrl);
        }
        checkForContentUpdates();
    }

    @Override protected void onResume() {
        super.onResume();
        checkForContentUpdates();
    }

    private void checkForContentUpdates() {
        long now = System.currentTimeMillis();
        if (updateCheckRunning || now - lastUpdateCheckAt < CHECK_INTERVAL_MS) return;
        updateCheckRunning = true;
        lastUpdateCheckAt = now;
        updateExecutor.execute(() -> {
            boolean updated = false;
            try {
                byte[] manifestBytes = readBytes(RELEASE_BASE + "manifest.json", MAX_MANIFEST_BYTES);
                byte[] manifestSignature = readBytes(RELEASE_BASE + "manifest.sig", 16 * 1024);
                verifyManifestSignature(manifestBytes, manifestSignature);
                JSONObject manifest = new JSONObject(new String(manifestBytes, StandardCharsets.UTF_8));
                String version = manifest.getString("version");
                if (!version.matches("[0-9a-fA-F]{40}")) throw new IOException("Invalid content version");
                SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
                if (!version.equals(prefs.getString(VERSION_KEY, ""))) {
                    byte[] archive = readBytes(RELEASE_BASE + "jan-sahayak-content.zip", MAX_ARCHIVE_BYTES);
                    installVerifiedUpdate(archive, manifest);
                    prefs.edit().putString(VERSION_KEY, version).apply();
                    updated = true;
                }
            } catch (Exception ignored) {
                // Offline, missing release, or an invalid update: continue using the last good local copy.
            }
            final boolean showUpdated = updated;
            runOnUiThread(() -> {
                updateCheckRunning = false;
                if (showUpdated && webView != null && !isFinishing()) {
                    webView.clearCache(false);
                    webView.reload();
                    Toast.makeText(this, "Jan Sahayak updated with new guides.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void installVerifiedUpdate(byte[] archive, JSONObject remoteManifest) throws Exception {
        JSONArray files = remoteManifest.getJSONArray("files");
        Map<String, String> expected = new HashMap<>();
        for (int i = 0; i < files.length(); i++) {
            JSONObject item = files.getJSONObject(i);
            String path = item.getString("path");
            String hash = item.getString("sha256");
            if (!safeRelativePath(path) || !hash.matches("[0-9a-fA-F]{64}") || expected.put(path, hash) != null) throw new IOException("Invalid update manifest");
        }
        if (expected.isEmpty()) throw new IOException("Empty update manifest");

        File staging = new File(getFilesDir(), "jan-sahayak-update-staging");
        deleteRecursively(staging);
        if (!staging.mkdirs() && !staging.isDirectory()) throw new IOException("Cannot create update staging folder");

        Set<String> extracted = new HashSet<>();
        boolean embeddedManifestSeen = false;
        long totalBytes = 0L;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(new java.io.ByteArrayInputStream(archive)))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory()) continue;
                String path = entry.getName();
                if ("manifest.json".equals(path)) {
                    if (embeddedManifestSeen) throw new IOException("Duplicate embedded manifest");
                    JSONObject embedded = new JSONObject(new String(readZipEntry(zip, MAX_MANIFEST_BYTES), StandardCharsets.UTF_8));
                    if (!embedded.getString("version").equals(remoteManifest.getString("version"))) throw new IOException("Embedded manifest version mismatch");
                    JSONArray embeddedFiles = embedded.getJSONArray("files");
                    Map<String, String> embeddedExpected = new HashMap<>();
                    for (int j = 0; j < embeddedFiles.length(); j++) {
                        JSONObject item = embeddedFiles.getJSONObject(j);
                        String embeddedPath = item.getString("path");
                        String embeddedHash = item.getString("sha256");
                        if (!safeRelativePath(embeddedPath) || !embeddedHash.matches("[0-9a-fA-F]{64}")
                                || embeddedExpected.put(embeddedPath, embeddedHash) != null) throw new IOException("Invalid embedded manifest");
                    }
                    if (!embeddedExpected.equals(expected)) throw new IOException("Embedded manifest file list mismatch");
                    embeddedManifestSeen = true;
                    continue;
                }
                if (!safeRelativePath(path) || !expected.containsKey(path) || extracted.contains(path)) throw new IOException("Unexpected or duplicate update file");
                File out = new File(staging, path);
                File parent = out.getParentFile();
                if (parent != null && !parent.exists() && !parent.mkdirs()) throw new IOException("Cannot create update folder");
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long fileBytes = 0L;
                try (FileOutputStream stream = new FileOutputStream(out)) {
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = zip.read(buffer)) != -1) {
                        fileBytes += count;
                        totalBytes += count;
                        if (fileBytes > 12L * 1024L * 1024L || totalBytes > MAX_EXTRACTED_BYTES) throw new IOException("Update archive too large");
                        digest.update(buffer, 0, count);
                        stream.write(buffer, 0, count);
                    }
                }
                if (!expected.get(path).equalsIgnoreCase(toHex(digest.digest()))) throw new IOException("Update checksum mismatch");
                extracted.add(path);
            }
        }
        if (!embeddedManifestSeen || !extracted.equals(expected.keySet())) throw new IOException("Update archive incomplete or missing manifest");

        File backup = new File(getFilesDir(), "jan-sahayak-updates-backup");
        deleteRecursively(backup);
        if (updatesDirectory.exists() && !updatesDirectory.renameTo(backup)) throw new IOException("Cannot preserve previous update");
        if (!staging.renameTo(updatesDirectory)) {
            if (backup.exists()) backup.renameTo(updatesDirectory);
            throw new IOException("Cannot activate downloaded update");
        }
        deleteRecursively(backup);
    }

    private static void verifyManifestSignature(byte[] manifestBytes, byte[] signatureBytes) throws Exception {
        if (manifestBytes == null || manifestBytes.length == 0 || signatureBytes == null || signatureBytes.length == 0) {
            throw new IOException("Missing signed update manifest");
        }
        byte[] publicKeyBytes = Base64.decode(UPDATE_PUBLIC_KEY_DER_BASE64, Base64.DEFAULT);
        PublicKey publicKey = KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(publicKeyBytes));
        Signature verifier = Signature.getInstance("SHA256withRSA");
        verifier.initVerify(publicKey);
        verifier.update(manifestBytes);
        if (!verifier.verify(signatureBytes)) throw new IOException("Update manifest signature invalid");
    }

    private static boolean safeRelativePath(String path) {
        return path != null && !path.isEmpty() && !path.startsWith("/") && !path.contains("..")
                && path.indexOf((char) 92) < 0 && path.matches("[A-Za-z0-9._/-]+");
    }

    private static String mimeType(String path) {
        String lower = path.toLowerCase();
        if (lower.endsWith(".html") || lower.endsWith(".htm")) return "text/html";
        if (lower.endsWith(".css")) return "text/css";
        if (lower.endsWith(".js")) return "application/javascript";
        if (lower.endsWith(".json") || lower.endsWith(".webmanifest")) return "application/json";
        if (lower.endsWith(".svg")) return "image/svg+xml";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".woff2")) return "font/woff2";
        return "application/octet-stream";
    }

    private static String readUrl(String url, int maxBytes) throws IOException {
        return new String(readBytes(url, maxBytes), StandardCharsets.UTF_8);
    }

    private static byte[] readBytes(String address, int maxBytes) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(15000);
        connection.setInstanceFollowRedirects(true);
        connection.setUseCaches(false);
        connection.setRequestProperty("Cache-Control", "no-cache");
        connection.setRequestProperty("User-Agent", "JanSahayak-Android");
        connection.setRequestProperty("Accept", "application/octet-stream");
        try {
            int status = connection.getResponseCode();
            URL finalUrl = connection.getURL();
            if (!"https".equalsIgnoreCase(finalUrl.getProtocol()) || !isTrustedUpdateHost(finalUrl.getHost())) {
                throw new IOException("Untrusted update redirect");
            }
            if (status < 200 || status >= 300) throw new IOException("Update server unavailable");
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (output.size() + count > maxBytes) throw new IOException("Update download too large");
                    output.write(buffer, 0, count);
                }
                return output.toByteArray();
            }
        } finally {
            connection.disconnect();
        }
    }

    private static boolean isTrustedUpdateHost(String host) {
        if (host == null) return false;
        return "github.com".equalsIgnoreCase(host)
                || "release-assets.githubusercontent.com".equalsIgnoreCase(host)
                || "objects.githubusercontent.com".equalsIgnoreCase(host);
    }

    private static byte[] readZipEntry(InputStream input, int maxBytes) throws IOException {
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) {
                if (output.size() + count > maxBytes) throw new IOException("Embedded manifest too large");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte value : bytes) out.append(String.format("%02x", value & 0xff));
        return out.toString();
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) return;
        File[] children = file.listFiles();
        if (children != null) for (File child : children) deleteRecursively(child);
        file.delete();
    }

    @Override protected void onSaveInstanceState(Bundle outState) {
        if (webView != null) webView.saveState(outState);
        super.onSaveInstanceState(outState);
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.stopLoading();
            webView.destroy();
            webView = null;
        }
        updateExecutor.shutdownNow();
        super.onDestroy();
    }
}
