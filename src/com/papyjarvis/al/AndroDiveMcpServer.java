package com.papyjarvis.al;

import android.content.Context;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Local MCP JSON-RPC Server (127.0.0.1:8765) for AndroDive.
 * Exposes DeskDive-compatible tools (doctor, capture, tap, swipe, type, key, stop)
 * while enforcing the local human Confirm gate on destructive actions.
 */
public final class AndroDiveMcpServer {

    public static final int PORT = 8765;
    private static volatile boolean running = false;
    private static ServerSocket serverSocket;

    public static synchronized void start(Context ctx) {
        if (running) return;
        running = true;
        final Context appCtx = ctx.getApplicationContext();
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT, 8, InetAddress.getByName("127.0.0.1"));
                while (running) {
                    Socket client = serverSocket.accept();
                    new Thread(() -> handleClient(appCtx, client)).start();
                }
            } catch (Throwable ignored) {
            } finally {
                running = false;
            }
        }).start();
    }

    public static synchronized void stop() {
        running = false;
        try { if (serverSocket != null) serverSocket.close(); } catch (Throwable ignored) {}
        serverSocket = null;
    }

    public static boolean isRunning() {
        return running;
    }

    private static void handleClient(Context ctx, Socket sock) {
        try (Socket s = sock) {
            s.setSoTimeout(10000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            ByteArrayOutputStream hdrBuf = new ByteArrayOutputStream();
            int prev = 0, cur;
            int contentLen = 0;
            while ((cur = in.read()) != -1) {
                hdrBuf.write(cur);
                byte[] b = hdrBuf.toByteArray();
                int n = b.length;
                if (n >= 4 && b[n - 4] == '\r' && b[n - 3] == '\n' && b[n - 2] == '\r' && b[n - 1] == '\n') {
                    break;
                }
            }
            String headers = hdrBuf.toString(StandardCharsets.UTF_8.name());
            String firstLine = headers.split("\r\n")[0];
            for (String line : headers.split("\r\n")) {
                if (line.toLowerCase().startsWith("content-length:")) {
                    try { contentLen = Integer.parseInt(line.substring(15).trim()); } catch (Exception ignored) {}
                }
            }

            if (firstLine.startsWith("GET /health")) {
                writeHttp(out, 200, AndroDiveEngine.runDoctorJson(ctx).toString());
                return;
            }

            byte[] bodyBytes = new byte[Math.max(0, Math.min(contentLen, 512 * 1024))];
            int off = 0;
            while (off < bodyBytes.length) {
                int r = in.read(bodyBytes, off, bodyBytes.length - off);
                if (r < 0) break;
                off += r;
            }

            String reqBody = new String(bodyBytes, StandardCharsets.UTF_8);
            JSONObject req = new JSONObject(reqBody);
            Object id = req.opt("id");
            String method = req.optString("method", "");
            JSONObject params = req.optJSONObject("params");
            if (params == null) params = new JSONObject();

            JSONObject resp = new JSONObject().put("jsonrpc", "2.0");
            if (id != null) resp.put("id", id);

            if ("initialize".equals(method)) {
                resp.put("result", new JSONObject()
                    .put("protocolVersion", "2024-11-05")
                    .put("serverInfo", new JSONObject().put("name", "androdive").put("version", "1.0.0"))
                    .put("capabilities", new JSONObject().put("tools", new JSONObject())));
            } else if ("tools/list".equals(method)) {
                resp.put("result", new JSONObject().put("tools", buildToolsList()));
            } else if ("tools/call".equals(method)) {
                String name = params.optString("name", "");
                JSONObject args = params.optJSONObject("arguments");
                if (args == null) args = new JSONObject();
                resp.put("result", callTool(ctx, name, args));
            } else {
                resp.put("error", new JSONObject().put("code", -32601).put("message", "Method not found: " + method));
            }
            writeHttp(out, 200, resp.toString());
        } catch (Throwable ignored) {}
    }

    private static JSONArray buildToolsList() throws Exception {
        JSONArray arr = new JSONArray();
        arr.put(new JSONObject().put("name", "androdive_doctor").put("description", "Check Android privilege, permissions, capture and input latency."));
        arr.put(new JSONObject().put("name", "androdive_capture").put("description", "Capture current screen (JPEG base64) and UI element nodes."));
        arr.put(new JSONObject().put("name", "androdive_tap").put("description", "Tap screen coordinates (x, y)."));
        arr.put(new JSONObject().put("name", "androdive_swipe").put("description", "Swipe from (x1, y1) to (x2, y2)."));
        arr.put(new JSONObject().put("name", "androdive_type").put("description", "Type text into the focused field."));
        arr.put(new JSONObject().put("name", "androdive_key").put("description", "Send Android keycode (4=BACK, 3=HOME, 66=ENTER)."));
        arr.put(new JSONObject().put("name", "androdive_stop").put("description", "Emergency stop any running AndroDive automation."));
        return arr;
    }

    private static JSONObject callTool(Context ctx, String name, JSONObject args) throws Exception {
        String outText;
        switch (name) {
            case "androdive_doctor":
                outText = AndroDiveEngine.runDoctorJson(ctx).toString();
                break;
            case "androdive_capture": {
                AndroDiveEngine.CaptureFrame f = AndroDiveEngine.captureFrame(ctx);
                JSONObject res = new JSONObject()
                    .put("capture_ms", f.captureMs)
                    .put("foreground", ScreenVision.getForegroundApp())
                    .put("image_base64_len", f.base64Jpeg != null ? f.base64Jpeg.length() : 0)
                    .put("image_base64", f.base64Jpeg != null ? f.base64Jpeg : "");
                outText = res.toString();
                break;
            }
            case "androdive_tap": {
                int x = args.optInt("x", 0), y = args.optInt("y", 0);
                String label = args.optString("label", "");
                if (AndroDiveEngine.isDestructiveAction("tap", label, "")) {
                    if (!AndroDiveEngine.requestHumanConfirm(ctx, "Confirm MCP Tap?", "Target: " + label + " (" + x + "," + y + ")")) {
                        outText = "Cancelled by user at Confirm gate.";
                        break;
                    }
                }
                AndroDiveEngine.fastExec("input tap " + x + " " + y, 3000);
                outText = "Tapped (" + x + "," + y + ")";
                break;
            }
            case "androdive_swipe": {
                int x1 = args.optInt("x1", 540), y1 = args.optInt("y1", 1600);
                int x2 = args.optInt("x2", 540), y2 = args.optInt("y2", 600);
                AndroDiveEngine.fastExec("input swipe " + x1 + " " + y1 + " " + x2 + " " + y2 + " 300", 3000);
                outText = "Swiped";
                break;
            }
            case "androdive_type": {
                String text = args.optString("text", "");
                ScreenVision.typeTextUnicode(ctx, text);
                outText = "Typed text";
                break;
            }
            case "androdive_key": {
                int kc = args.optInt("keycode", 4);
                AndroDiveEngine.fastExec("input keyevent " + kc, 3000);
                outText = "Sent key " + kc;
                break;
            }
            case "androdive_stop":
                ScreenAgent.stop();
                outText = "Emergency stop triggered.";
                break;
            default:
                outText = "Unknown tool: " + name;
        }
        return new JSONObject().put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", outText)));
    }

    private static void writeHttp(OutputStream out, int code, String json) throws Exception {
        byte[] b = json.getBytes(StandardCharsets.UTF_8);
        String hdr = "HTTP/1.1 " + code + " OK\r\n"
            + "Content-Type: application/json; charset=utf-8\r\n"
            + "Content-Length: " + b.length + "\r\n"
            + "Connection: close\r\n\r\n";
        out.write(hdr.getBytes(StandardCharsets.US_ASCII));
        out.write(b);
        out.flush();
    }
}
