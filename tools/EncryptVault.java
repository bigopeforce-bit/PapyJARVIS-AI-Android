import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public class EncryptVault {
    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.err.println("Usage: EncryptVault <vault.dex> <creator_pic.jpg> <out_bin>");
            System.exit(1);
        }
        byte[] dex = readAll(new File(args[0]));
        byte[] img = readAll(new File(args[1]));

        ByteArrayOutputStream plain = new ByteArrayOutputStream();
        plain.write(ByteBuffer.allocate(4).putInt(dex.length).array());
        plain.write(dex);
        plain.write(img);

        byte[] key = deriveKey("com.papyjarvis.al");
        byte[] iv = new byte[12];
        new SecureRandom().nextBytes(iv);

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
        byte[] ct = cipher.doFinal(plain.toByteArray());

        File outFile = new File(args[2]);
        if (outFile.getParentFile() != null) outFile.getParentFile().mkdirs();
        try (FileOutputStream fos = new FileOutputStream(outFile)) {
            fos.write(iv);
            fos.write(ct);
        }
        System.out.println("Encrypted vault: " + outFile.getAbsolutePath() + " (" + outFile.length() + " bytes)");
    }

    private static byte[] deriveKey(String pkg) throws Exception {
        String s1 = "JRV#9x!v2";
        String s2 = "mQ7$kP4@";
        String s3 = "Zn8*L1wE";
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update((pkg + ":" + s1 + s2 + s3).getBytes(StandardCharsets.UTF_8));
        return md.digest();
    }

    private static byte[] readAll(File f) throws Exception {
        try (FileInputStream fis = new FileInputStream(f)) {
            byte[] b = new byte[(int) f.length()];
            int off = 0;
            while (off < b.length) {
                int r = fis.read(b, off, b.length - off);
                if (r < 0) break;
                off += r;
            }
            return b;
        }
    }
}
