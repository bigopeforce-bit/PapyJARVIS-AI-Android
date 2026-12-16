package com.papyjarvis.vault;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class CreatorCreditRenderer {

    private static final String CREATOR_NAME = "Md Jamal Uddin";
    private static final String CREATOR_ROLE = "CREATOR & ARCHITECT // PapyJARVIS-Al-Android-Al-Android";
    private static final String FB_TAG = "fb.com/jn.jamal.khan";
    private static final String FB_URL = "https://www.facebook.com/jn.jamal.khan";

    public static void show(final Activity activity, final byte[] photoBytes) {
        if (activity == null || activity.isFinishing()) return;

        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }

        float d = activity.getResources().getDisplayMetrics().density;

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding((int) (24 * d), (int) (24 * d), (int) (24 * d), (int) (20 * d));
        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.parseColor("#080E1E"));
        cardBg.setStroke((int) (1.5f * d), Color.parseColor("#00E5FF"));
        cardBg.setCornerRadius(22 * d);
        card.setBackground(cardBg);

        TextView badge = new TextView(activity);
        badge.setText("ENCRYPTED VAULT // VERIFIED");
        badge.setTextColor(Color.parseColor("#00E5FF"));
        badge.setTextSize(10.5f);
        badge.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        badge.setLetterSpacing(0.14f);
        badge.setPadding((int) (12 * d), (int) (4 * d), (int) (12 * d), (int) (4 * d));
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(Color.parseColor("#0C1C34"));
        badgeBg.setStroke((int) (1 * d), Color.parseColor("#1E3A5F"));
        badgeBg.setCornerRadius(14 * d);
        badge.setBackground(badgeBg);
        card.addView(badge);

        // Circular avatar with glowing cyan ring
        ImageView avatar = new ImageView(activity);
        int sizePx = (int) (126 * d);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(sizePx, sizePx);
        avLp.topMargin = (int) (18 * d);
        avLp.bottomMargin = (int) (14 * d);
        if (photoBytes != null && photoBytes.length > 0) {
            Bitmap raw = BitmapFactory.decodeByteArray(photoBytes, 0, photoBytes.length);
            if (raw != null) {
                avatar.setImageBitmap(makeCircular(raw, sizePx, (int) (3 * d)));
            }
        }
        card.addView(avatar, avLp);

        TextView nameTv = new TextView(activity);
        nameTv.setText(CREATOR_NAME);
        nameTv.setTextColor(Color.parseColor("#E6F7FF"));
        nameTv.setTextSize(21f);
        nameTv.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        nameTv.setGravity(Gravity.CENTER);
        card.addView(nameTv);

        TextView roleTv = new TextView(activity);
        roleTv.setText(CREATOR_ROLE);
        roleTv.setTextColor(Color.parseColor("#7DD3FC"));
        roleTv.setTextSize(11f);
        roleTv.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        roleTv.setLetterSpacing(0.08f);
        roleTv.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams roleLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        );
        roleLp.topMargin = (int) (4 * d);
        roleLp.bottomMargin = (int) (16 * d);
        card.addView(roleTv, roleLp);

        Button fbBtn = new Button(activity);
        fbBtn.setText("FACEBOOK  •  " + FB_TAG);
        fbBtn.setAllCaps(false);
        fbBtn.setTextColor(Color.parseColor("#E6F7FF"));
        fbBtn.setTextSize(12.5f);
        fbBtn.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        GradientDrawable fbBg = new GradientDrawable();
        fbBg.setColor(Color.parseColor("#112648"));
        fbBg.setStroke((int) (1 * d), Color.parseColor("#38BDF8"));
        fbBg.setCornerRadius(14 * d);
        fbBtn.setBackground(fbBg);
        fbBtn.setOnClickListener(v -> {
            try {
                activity.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(FB_URL)));
            } catch (Throwable ignored) {}
        });
        LinearLayout.LayoutParams fbLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int) (44 * d)
        );
        fbLp.bottomMargin = (int) (10 * d);
        card.addView(fbBtn, fbLp);

        Button closeBtn = new Button(activity);
        closeBtn.setText("CLOSE");
        closeBtn.setTextColor(Color.parseColor("#060A17"));
        closeBtn.setTextSize(12.5f);
        closeBtn.setTypeface(Typeface.SANS_SERIF, Typeface.BOLD);
        GradientDrawable clBg = new GradientDrawable();
        clBg.setColor(Color.parseColor("#00E5FF"));
        clBg.setCornerRadius(14 * d);
        closeBtn.setBackground(clBg);
        closeBtn.setOnClickListener(v -> dlg.dismiss());
        LinearLayout.LayoutParams clLp = new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, (int) (42 * d)
        );
        card.addView(closeBtn, clLp);

        dlg.setContentView(card);
        if (dlg.getWindow() != null) {
            dlg.getWindow().setLayout((int) (320 * d), ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private static Bitmap makeCircular(Bitmap src, int outSize, int ringPx) {
        Bitmap out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        float radius = outSize / 2f;

        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Bitmap scaled = Bitmap.createScaledBitmap(src, outSize, outSize, true);

        int save = canvas.saveLayer(0, 0, outSize, outSize, null);
        canvas.drawCircle(radius, radius, radius - ringPx, paint);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        canvas.drawBitmap(scaled, new Rect(0, 0, outSize, outSize), new Rect(0, 0, outSize, outSize), paint);
        paint.setXfermode(null);
        canvas.restoreToCount(save);

        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(ringPx);
        ring.setColor(Color.parseColor("#00E5FF"));
        canvas.drawCircle(radius, radius, radius - ringPx / 2f, ring);
        return out;
    }
}
