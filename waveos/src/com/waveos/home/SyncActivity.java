package com.waveos.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.Environment;
import android.view.View;
import android.view.WindowManager;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.util.Locale;

/**
 * Sync: while this screen is open the player serves a small web page on home Wi-Fi.
 * Songs dropped on that page are saved to the player's Music folder.
 */
public class SyncActivity extends WaveActivity {
    static final int PORT = 8080;
    static final long MAX_BYTES = 1024L * 1024 * 1024; // 1 GB per song is far more than any real song

    private WifiManager wifi;
    private WifiManager.WifiLock wifiLock;
    private volatile ServerSocket server;
    private volatile String status = "Waiting for songs";
    private volatile int received;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        wifi = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        wifiLock = wifi.createWifiLock(WifiManager.WIFI_MODE_FULL, "WaveOS Sync");
        view = new SyncView(this);
        setContentView(view);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!wifi.isWifiEnabled()) wifi.setWifiEnabled(true);
        wifiLock.acquire();
        startServer();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Only open while you're looking at Sync, so nobody can send songs at other times.
        try {
            if (server != null) server.close();
        } catch (IOException ignored) {
        }
        server = null;
        if (wifiLock.isHeld()) wifiLock.release();
        if (received > 0) Player.rescan();
    }

    @Override
    long tickMs() {
        return 1000; // Wi-Fi can connect while the screen is open
    }

    @Override
    void onWheel(int step) {
    }

    @Override
    void onSelect() {
    }

    private String address() {
        int ip = wifi.getConnectionInfo() == null ? 0 : wifi.getConnectionInfo().getIpAddress();
        if (ip == 0) return null;
        return String.format(Locale.US, "%d.%d.%d.%d:%d", ip & 255, ip >> 8 & 255, ip >> 16 & 255, ip >>> 24, PORT);
    }

    private void show(String s) {
        status = s;
        view.postInvalidate();
    }

    private void startServer() {
        final ServerSocket s;
        try {
            s = new ServerSocket(PORT);
            s.setReuseAddress(true);
        } catch (IOException e) {
            show("Sync couldn't start");
            return;
        }
        server = s;
        new Thread(new Runnable() {
            public void run() {
                while (!s.isClosed()) {
                    try {
                        Socket c = s.accept();
                        try {
                            c.setSoTimeout(30000);
                            handle(c.getInputStream(), c.getOutputStream());
                        } catch (IOException e) {
                            show("Transfer stopped. Try again");
                        } finally {
                            c.close();
                        }
                    } catch (IOException e) {
                        return; // closed in onPause
                    }
                }
            }
        }, "WaveOS Sync").start();
    }

    private void handle(InputStream in, OutputStream out) throws IOException {
        String[] request = readLine(in).split(" ");
        long length = -1;
        String host = null, origin = null;
        int headers = 0;
        for (String h = readLine(in); !h.isEmpty(); h = readLine(in)) {
            if (++headers > 100) throw new IOException("too many headers");
            int colon = h.indexOf(':');
            if (colon <= 0) continue;
            String key = h.substring(0, colon).trim(), value = h.substring(colon + 1).trim();
            if (key.equalsIgnoreCase("Content-Length")) {
                try {
                    length = Long.parseLong(value);
                } catch (NumberFormatException e) {
                    length = -1;
                }
            } else if (key.equalsIgnoreCase("Host")) {
                host = value;
            } else if (key.equalsIgnoreCase("Origin")) {
                origin = value;
            }
        }
        if (request.length < 2) {
            reply(out, "400 Bad Request", "text/plain", "Bad request");
        } else if (request[0].equals("POST") && !fromOurPage(host, origin)) {
            reply(out, "403 Forbidden", "text/plain", "Send songs from the Sync page");
        } else if (request[0].equals("GET") && request[1].equals("/")) {
            reply(out, "200 OK", "text/html; charset=utf-8", PAGE);
        } else if (request[0].equals("POST") && request[1].startsWith("/upload?name=")) {
            String name = cleanName(URLDecoder.decode(request[1].substring("/upload?name=".length()), "UTF-8"));
            File music = new File(Environment.getExternalStorageDirectory(), "Music");
            if (name == null) {
                reply(out, "400 Bad Request", "text/plain", "Only songs can be sent (mp3, m4a, aac, ogg, flac, wav)");
            } else if (length < 0 || length > MAX_BYTES) {
                reply(out, "400 Bad Request", "text/plain", "That file is too big");
            } else if (!music.isDirectory() && !music.mkdirs() || music.getUsableSpace() < length + 1024 * 1024) {
                reply(out, "507 Insufficient Storage", "text/plain", "The player is full");
            } else {
                save(in, length, music, name);
                received++;
                show("Got " + name);
                reply(out, "200 OK", "text/plain", "Saved");
            }
        } else {
            reply(out, "404 Not Found", "text/plain", "Not found");
        }
    }

    /** Write to a temporary file first, so a stopped transfer never leaves half a song in the library. */
    private void save(InputStream in, long length, File dir, String name) throws IOException {
        File part = new File(dir, "." + name + ".part");
        OutputStream f = new FileOutputStream(part);
        long done = 0;
        int lastPct = -1;
        try {
            byte[] buf = new byte[64 * 1024];
            while (done < length) {
                int n = in.read(buf, 0, (int) Math.min(buf.length, length - done));
                if (n < 0) throw new IOException("cut off");
                f.write(buf, 0, n);
                done += n;
                int pct = (int) (done * 100 / Math.max(1, length));
                if (pct != lastPct) {
                    lastPct = pct;
                    show("Getting " + name + "  " + pct + "%");
                }
            }
        } catch (IOException e) {
            f.close();
            part.delete();
            throw e;
        }
        f.close();
        File target = new File(dir, name);
        for (int i = 2; target.exists(); i++) {
            int dot = name.lastIndexOf('.');
            target = new File(dir, name.substring(0, dot) + " (" + i + ")" + name.substring(dot));
        }
        if (!part.renameTo(target)) {
            part.delete();
            throw new IOException("rename failed");
        }
    }

    /**
     * Stop other websites open on the computer from sending files: the browser marks their uploads with their
     * own Origin. Checking Host also stops tricks that point a website's name at the player's address.
     */
    private boolean fromOurPage(String host, String origin) {
        String addr = address();
        boolean hostOk = host != null && (host.equals(addr) || host.startsWith("127.0.0.1:") || host.startsWith("localhost:"));
        return hostOk && (origin == null || origin.equals("http://" + host));
    }

    /** The name comes from another computer: keep only a plain song file name, never a path. */
    static String cleanName(String raw) {
        String n = raw.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\x00-\\x1f:*?\"<>|]", "").trim();
        while (n.startsWith(".")) n = n.substring(1);
        if (n.length() > 150) n = n.substring(n.length() - 150);
        return Player.isSong(n.toLowerCase(Locale.US)) && n.lastIndexOf('.') > 0 ? n : null;
    }

    private static String readLine(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int b = in.read(); b != '\n'; b = in.read()) {
            if (b < 0) break;
            if (b != '\r') sb.append((char) b);
            if (sb.length() > 8192) throw new IOException("line too long");
        }
        return sb.toString();
    }

    private static void reply(OutputStream out, String code, String type, String body) throws IOException {
        byte[] b = body.getBytes("UTF-8");
        out.write(("HTTP/1.1 " + code + "\r\nContent-Type: " + type + "\r\nContent-Length: " + b.length
                + "\r\nConnection: close\r\n\r\n").getBytes("UTF-8"));
        out.write(b);
        out.flush();
    }

    class SyncView extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();

        SyncView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            float cx = w / 2f;

            fill.setColor(0xFF0A84FF);
            c.drawCircle(cx, 104, 34, fill);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(5);
            c.drawLine(cx, 86, cx, 120, line);
            c.drawLine(cx - 14, 106, cx, 120, line);
            c.drawLine(cx + 14, 106, cx, 120, line);

            text.setTextAlign(Paint.Align.CENTER);
            String addr = address();
            if (addr == null) {
                text.setTextSize(24);
                text.setColor(0xFFFFFFFF);
                c.drawText(wifi.isWifiEnabled() ? "Not on Wi-Fi yet" : "Turning on Wi-Fi…", cx, 190, text);
                text.setTextSize(17);
                text.setColor(Ui.GRAY);
                c.drawText("Join your home Wi-Fi in Solar's settings,", cx, 226, text);
                c.drawText("then open Sync again", cx, 250, text);
            } else {
                text.setTextSize(17);
                text.setColor(Ui.GRAY);
                c.drawText("On your computer, open", cx, 176, text);
                text.setTextSize(34);
                text.setColor(0xFFFFFFFF);
                c.drawText(addr, cx, 220, text);
                text.setTextSize(18);
                text.setColor(status.startsWith("Got") ? 0xFF34C759 : Ui.GRAY);
                c.drawText(Ui.fit(status, text, w - 40), cx, 270, text);
                if (received > 0) {
                    text.setColor(Ui.GRAY);
                    text.setTextSize(15);
                    c.drawText(received + (received == 1 ? " song" : " songs") + " added", cx, 300, text);
                }
            }
            text.setTextSize(14);
            text.setColor(Ui.GRAY);
            c.drawText("Keep this screen open while sending", cx, h - 16, text);
        }
    }

    private static final String PAGE = "<!doctype html><html><head><meta charset=utf-8>"
            + "<meta name=viewport content='width=device-width,initial-scale=1'><title>WaveOS Sync</title><style>"
            + "body{margin:0;min-height:100vh;display:grid;place-items:center;background:#04070d;color:#fff;"
            + "font:16px -apple-system,Segoe UI,Roboto,sans-serif}"
            + "#drop{width:min(520px,90vw);padding:48px 24px;border:2px dashed #2a4a74;border-radius:24px;text-align:center;"
            + "transition:border-color .2s,background .2s;cursor:pointer}"
            + "#drop.on{border-color:#0a84ff;background:#0a84ff14}"
            + "h1{margin:0 0 8px;font-size:28px}p{margin:0;color:#8e8e93}"
            + "ul{list-style:none;padding:0;margin:24px 0 0;text-align:left}"
            + "li{display:flex;justify-content:space-between;gap:12px;padding:10px 14px;margin-top:6px;background:#1c1c1e;border-radius:12px}"
            + "li span:last-child{color:#8e8e93;white-space:nowrap}li.ok span:last-child{color:#34c759}li.bad span:last-child{color:#fa2d48}"
            + "</style></head><body><div id=drop><h1>Drop songs here</h1><p>or click to pick them. They go straight to your Y1.</p>"
            + "<input id=pick type=file multiple accept='.mp3,.m4a,.aac,.ogg,.flac,.wav' hidden><ul id=list></ul></div><script>"
            + "const d=drop,q=[];let busy=false;"
            + "d.onclick=e=>{if(e.target.tagName!=='LI'&&e.target.tagName!=='SPAN')pick.click()};"
            + "pick.onchange=()=>add(pick.files);"
            + "d.ondragover=e=>{e.preventDefault();d.classList.add('on')};d.ondragleave=()=>d.classList.remove('on');"
            + "d.ondrop=e=>{e.preventDefault();d.classList.remove('on');add(e.dataTransfer.files)};"
            + "function add(fs){for(const f of fs){const li=document.createElement('li');"
            + "li.innerHTML='<span></span><span>Waiting</span>';li.firstChild.textContent=f.name;list.appendChild(li);q.push([f,li])}next()}"
            + "function next(){if(busy||!q.length)return;busy=true;const[f,li]=q.shift(),s=li.lastChild,x=new XMLHttpRequest();"
            + "x.open('POST','/upload?name='+encodeURIComponent(f.name));"
            + "x.upload.onprogress=e=>{s.textContent=Math.round(e.loaded*100/e.total)+'%'};"
            + "x.onload=()=>{li.className=x.status==200?'ok':'bad';s.textContent=x.status==200?'On your Y1':x.responseText;busy=false;next()};"
            + "x.onerror=()=>{li.className='bad';s.textContent='Lost connection. Is Sync still open?';busy=false;next()};"
            + "x.send(f)}"
            + "</script></body></html>";
}
