package com.papyjarvis.al;

import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Base64;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import javax.crypto.Cipher;

/**
 * Pure-Java In-App ADB TCP Client (127.0.0.1:<port>) for Non-Root Privilege Execution.
 * Gives non-rooted users uid=2000 (shell) access via Wireless Debugging / ADB TCP
 * without requiring any external virtual-root or helper app.
 */
public class AdbBridge {

    private static final int A_CNXN = 0x4e584e43;
    private static final int A_OPEN = 0x4e45504f;
    private static final int A_OKAY = 0x59414b4f;
    private static final int A_CLSE = 0x45534c43;
    private static final int A_WRTE = 0x45545257;
    private static final int A_AUTH = 0x48545541;

    private static final int AUTH_TOKEN = 1;
    private static final int AUTH_SIGNATURE = 2;
    private static final int AUTH_RSAPUBLICKEY = 3;

    private static final int A_VERSION = 0x01000000;
    private static final int MAX_PAYLOAD = 256 * 1024;

    private static KeyPair cachedKeyPair;

    private static synchronized KeyPair getOrCreateKeyPair(Context ctx) throws Exception {
        if (cachedKeyPair != null) return cachedKeyPair;
        File privFile = new File(ctx.getFilesDir(), "papyjarvis_adb_priv.der");
        File pubFile = new File(ctx.getFilesDir(), "papyjarvis_adb_pub.der");
        if (privFile.exists() && pubFile.exists()) {
            try {
                byte[] privBytes = readAll(privFile);
                byte[] pubBytes = readAll(pubFile);
                KeyFactory kf = KeyFactory.getInstance("RSA");
                PrivateKey priv = kf.generatePrivate(new PKCS8EncodedKeySpec(privBytes));
                java.security.PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(pubBytes));
                cachedKeyPair = new KeyPair(pub, priv);
                return cachedKeyPair;
            } catch (Exception ignored) {
            }
        }
        KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair kp = gen.generateKeyPair();
        writeAll(privFile, kp.getPrivate().getEncoded());
        writeAll(pubFile, kp.getPublic().getEncoded());
        cachedKeyPair = kp;
        return kp;
    }

    private static byte[] readAll(File f) throws IOException {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] buf = new byte[(int) f.length()];
            int off = 0;
            while (off < buf.length) {
                int r = fis.read(buf, off, buf.length - off);
                if (r < 0) break;
                off += r;
            }
            return buf;
        }
    }

    private static void writeAll(File f, byte[] data) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(f)) {
            fos.write(data);
        }
    }

    /**
     * Encodes an RSA-2048 public key into Android adbd's 524-byte RSAPublicKey struct + " papyjarvis@android\0".
     */
    private static byte[] encodeAdbPublicKey(RSAPublicKey pub) {
        final int keyWords = 64; // 2048 / 32
        BigInteger n = pub.getModulus();
        BigInteger r32 = BigInteger.ONE.shiftLeft(32);
        BigInteger n0 = n.mod(r32);
        BigInteger n0inv = n0.modInverse(r32).negate().mod(r32);
        BigInteger r = BigInteger.ONE.shiftLeft(2048);
        BigInteger rr = r.multiply(r).mod(n);

        ByteBuffer buf = ByteBuffer.allocate(524).order(ByteOrder.LITTLE_ENDIAN);
        buf.putInt(keyWords);
        buf.putInt(n0inv.intValue());

        BigInteger curN = n;
        for (int i = 0; i < keyWords; i++) {
            buf.putInt(curN.mod(r32).intValue());
            curN = curN.shiftRight(32);
        }
        BigInteger curRR = rr;
        for (int i = 0; i < keyWords; i++) {
            buf.putInt(curRR.mod(r32).intValue());
            curRR = curRR.shiftRight(32);
        }
        buf.putInt(pub.getPublicExponent().intValue());

        String b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP);
        byte[] text = (b64 + " papyjarvis@android\0").getBytes(StandardCharsets.UTF_8);
        return text;
    }

    private static final byte[] SHA1_PREFIX = new byte[] {
        0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
        0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14
    };

    private static byte[] signToken(PrivateKey priv, byte[] token) throws Exception {
        // adbd treats the 20-byte AUTH_TOKEN as a pre-computed SHA-1 digest (RSA_verify NID_sha1).
        byte[] digestInfo = new byte[SHA1_PREFIX.length + token.length];
        System.arraycopy(SHA1_PREFIX, 0, digestInfo, 0, SHA1_PREFIX.length);
        System.arraycopy(token, 0, digestInfo, SHA1_PREFIX.length, token.length);
        Cipher cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        cipher.init(Cipher.ENCRYPT_MODE, priv);
        return cipher.doFinal(digestInfo);
    }

    private static void sendPacket(OutputStream out, int cmd, int arg0, int arg1, byte[] data) throws IOException {
        int len = (data == null) ? 0 : data.length;
        int crc = 0;
        if (data != null) {
            for (byte b : data) crc += (b & 0xFF);
        }
        ByteBuffer hdr = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN);
        hdr.putInt(cmd);
        hdr.putInt(arg0);
        hdr.putInt(arg1);
        hdr.putInt(len);
        hdr.putInt(crc);
        hdr.putInt(cmd ^ 0xFFFFFFFF);
        out.write(hdr.array());
        if (len > 0) out.write(data);
        out.flush();
    }

    private static final class Packet {
        int cmd, arg0, arg1;
        byte[] data;
    }

    private static Packet readPacket(DataInputStream in) throws IOException {
        byte[] hdrBytes = new byte[24];
        in.readFully(hdrBytes);
        ByteBuffer hdr = ByteBuffer.wrap(hdrBytes).order(ByteOrder.LITTLE_ENDIAN);
        Packet p = new Packet();
        p.cmd = hdr.getInt();
        p.arg0 = hdr.getInt();
        p.arg1 = hdr.getInt();
        int len = hdr.getInt();
        hdr.getInt(); // crc
        hdr.getInt(); // magic
        if (len < 0 || len > MAX_PAYLOAD * 2) {
            throw new IOException("Invalid ADB payload size: " + len);
        }
        p.data = new byte[len];
        if (len > 0) in.readFully(p.data);
        return p;
    }

    public static boolean isPortOpen(int port, int timeoutMs) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress("127.0.0.1", port), timeoutMs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static boolean isShizukuInstalled(Context ctx) {
        if (ctx == null) return false;
        try {
            ctx.getPackageManager().getPackageInfo("moe.shizuku.privileged.api", 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    public static int detectAdbPort(Context ctx) {
        if (ctx == null) return 0;
        int saved = PapyJarvisPrefs.getAdbPort(ctx);
        if (isPortOpen(saved, 300)) return saved;
        int[] cands = {5555, 5554, 5560, 5561, 5556, 5570};
        for (int p : cands) {
            if (p <= 0 || p > 65535) continue;
            if (isPortOpen(p, 300)) return p;
        }
        return saved;
    }

    public static boolean isAdbReady(Context ctx) {
        if (ctx == null) return false;
        int port = detectAdbPort(ctx);
        if (!isPortOpen(port, 400)) return false;
        RootShell.ExecResult res = exec(ctx, "id", 2500);
        return res.exitCode == 0 && res.stdout != null && res.stdout.contains("uid=");
    }

    public static boolean ensureAdbConnected(Context ctx) {
        if (ctx == null) return false;
        int port = detectAdbPort(ctx);
        if (port > 0 && port != PapyJarvisPrefs.getAdbPort(ctx)) {
            PapyJarvisPrefs.setAdbPort(ctx, port);
        }
        if (!isAdbReady(ctx)) {
            // Trigger the wireless ADB authorization handshake ("Allow" prompt on the phone).
            RootShell.ExecResult r = exec(ctx, "id", 20000);
            if (r.exitCode == 0 && r.stdout != null && r.stdout.contains("uid=")) {
                RootShell.invalidatePrivilegeCache();
                return true;
            }
        }
        return isAdbReady(ctx);
    }

    public static RootShell.ExecResult exec(Context ctx, String command, long timeoutMs) {
        if (ctx == null) {
            return new RootShell.ExecResult(-1, "", "No context for ADB bridge");
        }
        int port = PapyJarvisPrefs.getAdbPort(ctx);
        int readTimeout = (int) Math.max(2500L, timeoutMs);
        try (Socket sock = new Socket()) {
            sock.connect(new InetSocketAddress("127.0.0.1", port), 2000);
            sock.setSoTimeout(readTimeout);

            OutputStream out = sock.getOutputStream();
            DataInputStream in = new DataInputStream(sock.getInputStream());
            KeyPair kp = getOrCreateKeyPair(ctx);

            byte[] cnxnBanner = "host::features=shell_v2,cmd\0".getBytes(StandardCharsets.UTF_8);
            sendPacket(out, A_CNXN, A_VERSION, MAX_PAYLOAD, cnxnBanner);

            boolean sentSig = false;
            boolean connected = false;
            long deadline = System.currentTimeMillis() + readTimeout;

            while (!connected && System.currentTimeMillis() < deadline) {
                Packet p = readPacket(in);
                if (p.cmd == A_CNXN) {
                    connected = true;
                    break;
                } else if (p.cmd == A_AUTH && p.arg0 == AUTH_TOKEN) {
                    if (!sentSig) {
                        sentSig = true;
                        byte[] sig = signToken(kp.getPrivate(), p.data);
                        sendPacket(out, A_AUTH, AUTH_SIGNATURE, 0, sig);
                    } else {
                        byte[] pub = encodeAdbPublicKey((RSAPublicKey) kp.getPublic());
                        sendPacket(out, A_AUTH, AUTH_RSAPUBLICKEY, 0, pub);
                    }
                }
            }

            if (!connected) {
                return new RootShell.ExecResult(-1, "", "ADB authorization timed out on 127.0.0.1:" + port);
            }

            int localId = 1;
            int remoteId = 0;
            byte[] dest = ("shell:" + command + "\0").getBytes(StandardCharsets.UTF_8);
            sendPacket(out, A_OPEN, localId, 0, dest);

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            while (System.currentTimeMillis() < deadline) {
                Packet p = readPacket(in);
                if (p.cmd == A_OKAY) {
                    if (remoteId == 0) remoteId = p.arg0;
                } else if (p.cmd == A_WRTE) {
                    if (p.data != null && p.data.length > 0) {
                        output.write(p.data);
                    }
                    if (remoteId == 0) remoteId = p.arg0;
                    sendPacket(out, A_OKAY, localId, remoteId, null);
                } else if (p.cmd == A_CLSE) {
                    if (remoteId == 0) remoteId = p.arg0;
                    sendPacket(out, A_CLSE, localId, remoteId, null);
                    break;
                }
            }

            String text = output.toString(StandardCharsets.UTF_8.name()).trim();
            return new RootShell.ExecResult(0, text, "");
        } catch (Exception e) {
            return new RootShell.ExecResult(-1, "", "ADB bridge error (127.0.0.1:" + port + "): " + e.getMessage());
        }
    }
}
