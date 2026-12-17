package com.papyjarvis.al;

import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Voice camera: take a photo/selfie, scan document to PDF, read QR/barcode aloud. */
public final class VoiceCamera {
    private VoiceCamera() {}

    public static String handleCommand(Context ctx, String cmd) {
        if (ctx == null || cmd == null) return null;
        String lc = cmd.trim().toLowerCase(Locale.ROOT);
        String mode = null;
        if (lc.equals("take a photo") || lc.equals("take photo") || lc.equals("photo")
                || lc.equals("camera") || lc.equals("open camera") || lc.equals("snap a photo")) {
            mode = "vision";
        } else if (lc.equals("selfie") || lc.equals("take a selfie") || lc.equals("front camera")) {
            mode = "selfie";
        } else if (lc.equals("scan document") || lc.equals("scan to pdf") || lc.equals("document scan")
                || lc.equals("scan a document") || lc.equals("make a pdf")) {
            mode = "doc";
        } else if (lc.contains("qr") || lc.equals("scan code") || lc.equals("scan barcode") || lc.equals("read barcode")) {
            mode = "qr";
        }
        if (mode == null) return null;
        return launch(ctx, mode);
    }

    /** Opens MainActivity's camera capture with a pending mode. */
    private static String launch(Context ctx, String mode) {
        try {
            PapyJarvisPrefs.setPendingCameraMode(ctx, mode);
            Intent i = new Intent(ctx, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            i.putExtra("papy_action", "camera_capture");
            i.putExtra("papy_camera_mode", mode);
            ctx.startActivity(i);
            if ("doc".equals(mode)) return "Camera open for document scan, Sir. Frame the page and capture.";
            if ("qr".equals(mode)) return "Camera open, Sir. Point at a QR or barcode and capture; I'll read it aloud.";
            if ("selfie".equals(mode)) return "Front camera open for a selfie, Sir. Say cheese.";
            return "Camera open, Sir. Capture when ready and I'll describe it.";
        } catch (Throwable t) {
            return "Couldn't open the camera: " + t.getMessage();
        }
    }

    /** Saves a captured bitmap to the app's Pictures folder; returns the path. */
    public static String savePhoto(Context ctx, Bitmap bmp, String prefix) {
        try {
            File dir = new File(ctx.getExternalFilesDir(null), "Pictures");
            if (!dir.exists()) dir.mkdirs();
            String name = prefix + "_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".jpg";
            File out = new File(dir, name);
            java.io.OutputStream os = new java.io.FileOutputStream(out);
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, os);
            os.close();
            try { MediaStore.Images.Media.insertImage(ctx.getContentResolver(), out.getAbsolutePath(), name, "PapyJARVIS photo"); }
            catch (Throwable ignored) {}
            return out.getAbsolutePath();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Builds a single-image PDF from a captured bitmap; returns the path. */
    public static String saveDocumentPdf(Context ctx, Bitmap bmp) {
        try {
            File dir = new File(ctx.getExternalFilesDir(null), "Documents");
            if (!dir.exists()) dir.mkdirs();
            File out = new File(dir, "scan_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".pdf");
            android.graphics.pdf.PdfDocument doc = new android.graphics.pdf.PdfDocument();
            android.graphics.pdf.PdfDocument.PageInfo info = new android.graphics.pdf.PdfDocument.PageInfo.Builder(bmp.getWidth(), bmp.getHeight(), 1).create();
            android.graphics.pdf.PdfDocument.Page page = doc.startPage(info);
            page.getCanvas().drawBitmap(bmp, 0, 0, null);
            doc.finishPage(page);
            java.io.OutputStream os = new java.io.FileOutputStream(out);
            doc.writeTo(os);
            os.close();
            doc.close();
            return out.getAbsolutePath();
        } catch (Throwable t) {
            return null;
        }
    }

    /** Reads a bitmap from a Uri (utility for image pickers). */
    public static Bitmap readBitmap(Context ctx, Uri uri) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                android.graphics.ImageDecoder.Source src = android.graphics.ImageDecoder.createSource(ctx.getContentResolver(), uri);
                return android.graphics.ImageDecoder.decodeBitmap(src);
            }
            return MediaStore.Images.Media.getBitmap(ctx.getContentResolver(), uri);
        } catch (Throwable t) {
            try { return BitmapFactory.decodeStream(ctx.getContentResolver().openInputStream(uri)); }
            catch (Throwable ignored) { return null; }
        }
    }
}
