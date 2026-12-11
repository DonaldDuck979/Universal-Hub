package com.universalhub.app;

import android.content.Context;
import android.net.wifi.WifiManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/** Talks to a Roku over its local-network control API (ECP, port 8060). */
public class Roku {

    public static class RokuException extends Exception {
        public final boolean unreachable;

        public RokuException(String message, boolean unreachable) {
            super(message);
            this.unreachable = unreachable;
        }
    }

    static final Set<String> KEYS = new HashSet<>(Arrays.asList(
            "Home", "Back", "Select", "Up", "Down", "Left", "Right",
            "Play", "Rev", "Fwd", "InstantReplay", "Info", "Search",
            "Backspace", "Enter",
            "VolumeUp", "VolumeDown", "VolumeMute",
            "Power", "PowerOff", "PowerOn",
            "ChannelUp", "ChannelDown", "InputTuner",
            "InputHDMI1", "InputHDMI2", "InputHDMI3", "InputHDMI4", "InputAV1",
            "FindRemote"));

    static final String NETWORK_ACCESS_HELP =
            "The Roku refused the command. On the TV go to Settings > System > "
            + "Advanced system settings > Control by mobile apps > Network access "
            + "and set it to Default or Permissive.";

    final String ip;
    private final String base;
    private final int timeoutMs;

    public Roku(String ip) {
        this(ip, 3000);
    }

    public Roku(String ip, int timeoutMs) {
        this.ip = ip;
        this.base = "http://" + ip + ":8060";
        this.timeoutMs = timeoutMs;
    }

    // ---------------------------------------------------------------- low level
    private byte[] request(String method, String path, int timeout) throws RokuException {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(base + path).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(timeout);
            c.setReadTimeout(timeout);
            c.setUseCaches(false);
            if ("POST".equals(method)) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(0);
                c.getOutputStream().close();
            }
            int code = c.getResponseCode();
            if (code == 403) throw new RokuException(NETWORK_ACCESS_HELP, false);
            if (code == 404) throw new RokuException("The Roku doesn't support that command.", false);
            if (code >= 400) throw new RokuException("The Roku returned an error (HTTP " + code + ").", false);
            try (InputStream in = c.getInputStream()) {
                return readAll(in);
            }
        } catch (IOException e) {
            throw new RokuException("Can't reach the Roku at " + ip
                    + ". Make sure it's on and on the same Wi-Fi as this phone.", true);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private void post(String path) throws RokuException {
        request("POST", path, timeoutMs);
    }

    private Element getXml(String path) throws RokuException {
        byte[] body = request("GET", path, timeoutMs);
        try {
            Document doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                    .parse(new ByteArrayInputStream(body));
            return doc.getDocumentElement();
        } catch (Exception e) {
            throw new RokuException("The Roku sent back something unexpected.", false);
        }
    }

    private static String text(Element root, String tag) {
        NodeList list = root.getElementsByTagName(tag);
        if (list.getLength() == 0) return "";
        String t = list.item(0).getTextContent();
        return t == null ? "" : t.trim();
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception e) {
            return s;
        }
    }

    // ---------------------------------------------------------------- commands
    private static void checkKey(String key) {
        if (!KEYS.contains(key)) throw new IllegalArgumentException("Unknown key: " + key);
    }

    public void keypress(String key) throws RokuException {
        checkKey(key);
        post("/keypress/" + key);
    }

    public void keydown(String key) throws RokuException {
        checkKey(key);
        post("/keydown/" + key);
    }

    public void keyup(String key) throws RokuException {
        checkKey(key);
        post("/keyup/" + key);
    }

    public void typeText(String text) throws RokuException {
        int count = 0;
        for (int i = 0; i < text.length() && count < 200; ) {
            int cp = text.codePointAt(i);
            post("/keypress/Lit_" + enc(new String(Character.toChars(cp))));
            i += Character.charCount(cp);
            count++;
        }
    }

    public void launch(String appId) throws RokuException {
        post("/launch/" + enc(appId));
    }

    // ---------------------------------------------------------------- queries
    public JSONArray apps() throws RokuException {
        Element root = getXml("/query/apps");
        JSONArray out = new JSONArray();
        NodeList list = root.getElementsByTagName("app");
        try {
            for (int i = 0; i < list.getLength(); i++) {
                Element app = (Element) list.item(i);
                String id = app.getAttribute("id");
                String name = app.getTextContent() == null ? "" : app.getTextContent().trim();
                String type = app.getAttribute("type");
                out.put(new JSONObject()
                        .put("id", id)
                        .put("name", name.isEmpty() ? id : name)
                        .put("type", type.isEmpty() ? "appl" : type));
            }
        } catch (JSONException ignored) {
        }
        return out;
    }

    public JSONObject activeApp() throws RokuException {
        Element root = getXml("/query/active-app");
        NodeList list = root.getElementsByTagName("app");
        try {
            if (list.getLength() == 0) return null;
            Element app = (Element) list.item(0);
            String id = app.getAttribute("id");
            String name = app.getTextContent() == null ? "" : app.getTextContent().trim();
            if (id.isEmpty()) return new JSONObject().put("id", JSONObject.NULL).put("name", name.isEmpty() ? "Home" : name);
            return new JSONObject().put("id", id).put("name", name);
        } catch (JSONException e) {
            return null;
        }
    }

    public JSONObject deviceInfo() throws RokuException {
        Element root = getXml("/query/device-info");
        String name = text(root, "user-device-name");
        if (name.isEmpty()) name = text(root, "friendly-device-name");
        if (name.isEmpty()) name = text(root, "model-name");
        if (name.isEmpty()) name = "Roku";
        try {
            return new JSONObject()
                    .put("ip", ip)
                    .put("name", name)
                    .put("model", text(root, "model-name"))
                    .put("serial", text(root, "serial-number"))
                    .put("is_tv", "true".equalsIgnoreCase(text(root, "is-tv")))
                    .put("power", text(root, "power-mode"));
        } catch (JSONException e) {
            throw new RokuException("The Roku sent back something unexpected.", false);
        }
    }

    /** Any ECP request, for features added later in the UI without a new app build. */
    public String raw(String method, String path) throws RokuException {
        if (!("GET".equals(method) || "POST".equals(method)) || !path.matches("/[A-Za-z0-9/_.%?=&,:+-]*")
                || path.contains("..")) {
            throw new IllegalArgumentException("Bad request");
        }
        return new String(request(method, path, timeoutMs), StandardCharsets.UTF_8);
    }

    public byte[] icon(String appId) throws RokuException {
        return request("GET", "/query/icon/" + enc(appId), 5000);
    }

    // ---------------------------------------------------------------- discovery
    private static final Pattern LOCATION =
            Pattern.compile("(?im)^location:\\s*http://([\\d.]+):\\d+");

    /** Finds Rokus on the Wi-Fi with an SSDP search. */
    public static List<JSONObject> discover(Context ctx, int timeoutMs) {
        List<String> ips = new ArrayList<>();
        WifiManager wifi = (WifiManager) ctx.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiManager.MulticastLock lock = null;
        DatagramSocket sock = null;
        try {
            if (wifi != null) {
                lock = wifi.createMulticastLock("universal-hub");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            String msg = "M-SEARCH * HTTP/1.1\r\n"
                    + "Host: 239.255.255.250:1900\r\n"
                    + "Man: \"ssdp:discover\"\r\n"
                    + "ST: roku:ecp\r\n"
                    + "MX: 2\r\n\r\n";
            byte[] data = msg.getBytes(StandardCharsets.US_ASCII);
            InetAddress group = InetAddress.getByName("239.255.255.250");
            sock = new DatagramSocket();
            sock.setSoTimeout(400);
            for (int i = 0; i < 2; i++) sock.send(new DatagramPacket(data, data.length, group, 1900));

            long end = System.currentTimeMillis() + timeoutMs;
            byte[] buf = new byte[4096];
            while (System.currentTimeMillis() < end) {
                DatagramPacket pkt = new DatagramPacket(buf, buf.length);
                try {
                    sock.receive(pkt);
                } catch (SocketTimeoutException e) {
                    continue;
                }
                String reply = new String(pkt.getData(), 0, pkt.getLength(), StandardCharsets.UTF_8);
                Matcher m = LOCATION.matcher(reply);
                if (m.find() && !ips.contains(m.group(1))) ips.add(m.group(1));
            }
        } catch (IOException ignored) {
        } finally {
            if (sock != null) sock.close();
            if (lock != null && lock.isHeld()) lock.release();
        }

        List<JSONObject> devices = new ArrayList<>();
        for (String ip : ips) {
            try {
                devices.add(new Roku(ip, 2000).deviceInfo());
            } catch (RokuException e) {
                try {
                    devices.add(new JSONObject().put("ip", ip).put("name", "Roku (" + ip + ")")
                            .put("model", "").put("serial", ""));
                } catch (JSONException ignored) {
                }
            }
        }
        return devices;
    }
}
