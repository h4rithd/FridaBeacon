package com.h4rithd.fridabeacon;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLHandshakeException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import org.json.JSONArray;
import org.json.JSONObject;

/** HTTPS downloader used by the module on Android without a curl dependency. */
public final class Fetcher {
    private static final String API = "https://api.github.com/repos/frida/frida/releases/latest";
    private static final String USER_AGENT = "FridaBeacon/1.1";
    /** Opt-in switch for interception setups whose CA is not installed anywhere on the device. */
    private static final File INSECURE_FLAG = new File("/data/adb/fridabeacon-insecure-tls");
    private static SSLSocketFactory socketFactory;
    private static boolean insecure;

    /** Every CA the device trusts, in any store, so intercepting proxies such as Burp work. */
    private static final String[] CA_DIRECTORIES = {
        "/apex/com.android.conscrypt/cacerts",
        "/system/etc/security/cacerts",
    };

    private static void addDirectory(File directory, CertificateFactory factory, List<X509Certificate> certificates) {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (!file.isFile()) {
                continue;
            }
            try (InputStream input = new FileInputStream(file)) {
                for (Certificate certificate : factory.generateCertificates(input)) {
                    if (certificate instanceof X509Certificate) {
                        certificates.add((X509Certificate) certificate);
                    }
                }
            } catch (Exception ignored) {
                // Unreadable or non-certificate files are skipped.
            }
        }
    }

    private static List<X509Certificate> deviceAuthorities() throws Exception {
        CertificateFactory factory = CertificateFactory.getInstance("X.509");
        List<X509Certificate> certificates = new ArrayList<>();
        for (String path : CA_DIRECTORIES) {
            addDirectory(new File(path), factory, certificates);
        }
        File[] users = new File("/data/misc/user").listFiles();
        if (users != null) {
            for (File user : users) {
                addDirectory(new File(user, "cacerts-added"), factory, certificates);
            }
        }
        File[] modules = new File("/data/adb/modules").listFiles();
        if (modules != null) {
            for (File module : modules) {
                if (!new File(module, "disable").exists() && !new File(module, "remove").exists()) {
                    addDirectory(new File(module, "system/etc/security/cacerts"), factory, certificates);
                }
            }
        }
        return certificates;
    }

    private static X509TrustManager platformTrustManager() throws Exception {
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init((KeyStore) null);
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509TrustManager) {
                return (X509TrustManager) manager;
            }
        }
        throw new IllegalStateException("No platform trust manager");
    }

    private static X509TrustManager deviceTrustManager() throws Exception {
        KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
        store.load(null, null);
        int index = 0;
        for (X509Certificate certificate : deviceAuthorities()) {
            store.setCertificateEntry("ca" + index++, certificate);
        }
        TrustManagerFactory factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(store);
        for (TrustManager manager : factory.getTrustManagers()) {
            if (manager instanceof X509TrustManager) {
                return (X509TrustManager) manager;
            }
        }
        throw new IllegalStateException("No device trust manager");
    }

    private static SSLSocketFactory socketFactory() throws Exception {
        if (socketFactory != null) {
            return socketFactory;
        }
        final X509TrustManager platform = platformTrustManager();
        X509TrustManager device = null;
        try {
            device = deviceTrustManager();
        } catch (Exception error) {
            System.err.println("FridaBeacon: device CA stores unavailable: " + error.getMessage());
        }
        final X509TrustManager extra = device;
        insecure = INSECURE_FLAG.exists();
        if (insecure) {
            System.err.println("FridaBeacon: WARNING " + INSECURE_FLAG + " exists; TLS certificates are NOT verified");
        }
        X509TrustManager combined = new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
                platform.checkClientTrusted(chain, type);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
                if (insecure) {
                    return;
                }
                try {
                    platform.checkServerTrusted(chain, type);
                } catch (CertificateException platformError) {
                    if (extra == null) {
                        throw platformError;
                    }
                    extra.checkServerTrusted(chain, type);
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return platform.getAcceptedIssuers();
            }
        };
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, new TrustManager[] {combined}, null);
        socketFactory = context.getSocketFactory();
        return socketFactory;
    }

    private static HttpsURLConnection open(String address) throws Exception {
        return open(address, 0);
    }

    private static HttpsURLConnection open(String address, int redirects) throws Exception {
        URL url = new URL(address);
        if (!"https".equals(url.getProtocol())) {
            throw new IllegalArgumentException("HTTPS is required");
        }
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        if (!(connection instanceof HttpsURLConnection)) {
            throw new IllegalArgumentException("HTTPS connection is required");
        }
        HttpsURLConnection secure = (HttpsURLConnection) connection;
        secure.setSSLSocketFactory(socketFactory());
        if (insecure) {
            secure.setHostnameVerifier(new HostnameVerifier() {
                @Override
                public boolean verify(String host, SSLSession session) {
                    return true;
                }
            });
        }
        secure.setConnectTimeout(15000);
        secure.setReadTimeout(60000);
        // Redirects are followed manually so every hop uses the same trust settings.
        secure.setInstanceFollowRedirects(false);
        secure.setRequestProperty("User-Agent", USER_AGENT);
        secure.setRequestProperty("Accept", "application/vnd.github+json");
        int status;
        try {
            status = secure.getResponseCode();
        } catch (SSLHandshakeException error) {
            throw new IllegalStateException("TLS certificate rejected for " + url.getHost()
                    + " (" + error.getMessage() + "). Install your proxy CA on the device, or create "
                    + INSECURE_FLAG + " to skip TLS verification", error);
        }
        if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
            String location = secure.getHeaderField("Location");
            secure.disconnect();
            if (location == null || redirects >= 5) {
                throw new IllegalStateException("Too many or invalid redirects");
            }
            return open(new URL(url, location).toString(), redirects + 1);
        }
        if (status != 200) {
            throw new IllegalStateException("HTTP " + status);
        }
        return secure;
    }

    private static String hex(byte[] bytes) {
        StringBuilder result = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            result.append(Character.forDigit((value >> 4) & 15, 16));
            result.append(Character.forDigit(value & 15, 16));
        }
        return result.toString();
    }

    private static void metadata(String arch) throws Exception {
        HttpsURLConnection connection = open(API);
        byte[] bytes;
        try (InputStream input = connection.getInputStream();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[16384];
            int count;
            while ((count = input.read(chunk)) != -1) {
                output.write(chunk, 0, count);
            }
            bytes = output.toByteArray();
        } finally {
            connection.disconnect();
        }
        JSONObject release = new JSONObject(new String(bytes, "UTF-8"));
        String version = release.getString("tag_name");
        if (!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+")) {
            throw new IllegalStateException("Unexpected release version");
        }
        String target = "frida-server-" + version + "-android-" + arch + ".xz";
        JSONArray assets = release.getJSONArray("assets");
        for (int index = 0; index < assets.length(); index++) {
            JSONObject asset = assets.getJSONObject(index);
            if (target.equals(asset.getString("name"))) {
                String digest = asset.getString("digest");
                if (!digest.matches("sha256:[0-9a-f]{64}")) {
                    throw new IllegalStateException("Missing official SHA-256 digest");
                }
                System.out.println(version + " " + digest.substring(7));
                return;
            }
        }
        throw new IllegalStateException("No Android server asset for " + arch);
    }

    private static void fetch(String arch, String version, String digest, File output) throws Exception {
        if (!version.matches("[0-9]+\\.[0-9]+\\.[0-9]+") ||
                !digest.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("Invalid release metadata");
        }
        String asset = "frida-server-" + version + "-android-" + arch + ".xz";
        String address = "https://github.com/frida/frida/releases/download/" + version + "/" + asset;
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        HttpsURLConnection connection = open(address);
        try (InputStream input = connection.getInputStream();
             FileOutputStream file = new FileOutputStream(output)) {
            byte[] chunk = new byte[16384];
            int count;
            while ((count = input.read(chunk)) != -1) {
                file.write(chunk, 0, count);
                sha256.update(chunk, 0, count);
            }
        } catch (Exception error) {
            output.delete();
            throw error;
        } finally {
            connection.disconnect();
        }
        if (!digest.equals(hex(sha256.digest()))) {
            output.delete();
            throw new IllegalStateException("Official release SHA-256 mismatch");
        }
        System.out.println("Verified " + asset);
    }

    public static void main(String[] args) {
        try {
            if (args.length < 2 || !args[1].matches("arm|arm64|x86|x86_64")) {
                throw new IllegalArgumentException("Usage: Fetcher metadata ARCH | fetch ARCH VERSION SHA256 OUTPUT");
            }
            if ("metadata".equals(args[0]) && args.length == 2) {
                metadata(args[1]);
            } else if ("fetch".equals(args[0]) && args.length == 5) {
                fetch(args[1], args[2], args[3], new File(args[4]));
            } else {
                throw new IllegalArgumentException("Invalid arguments");
            }
        } catch (Exception error) {
            System.err.println("FridaBeacon: " + error.getMessage());
            System.exit(1);
        }
    }
}
