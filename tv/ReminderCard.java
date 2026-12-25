package cn.qsd.tv;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;

/** Shared by the TV activity and its non-interactive system overlay. */
final class ReminderCard extends FrameLayout {
    private final float unit;
    private int px(int n) { return Math.round(n * unit); }
    private GradientDrawable rounded(int color, int radius, int stroke, int border) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(px(radius));
        g.setColor(color);
        if (stroke > 0) g.setStroke(px(stroke), border);
        return g;
    }
    private TextView label(String s, int size, int color) {
        TextView v = new TextView(getContext());
        v.setText(s);
        v.setTextColor(color);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setIncludeFontPadding(false);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size));
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    ReminderCard(Context c, String name, int type, Bitmap photo, boolean preview) {
        super(c);
        android.util.DisplayMetrics m = getResources().getDisplayMetrics();
        unit = Math.min(m.widthPixels / 1280f, m.heightPixels / 720f);
        setBackgroundColor(0x88140e0a);
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = rounded(0xfffff9ef, 46, 3, Color.WHITE);
        bg.setColors(new int[]{0xffffebd1, 0xfffffaf2});
        bg.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        card.setBackground(bg);
        card.setPadding(px(3),px(3),px(3),px(3));
        card.setClipToOutline(true);
        card.setElevation(px(16));
        addView(card, new LayoutParams(px(856), px(366), Gravity.CENTER));
        LinearLayout body = new LinearLayout(c);
        body.setPadding(px(48),0,px(32),0);
        body.setGravity(Gravity.CENTER_VERTICAL);
        card.addView(body, new LinearLayout.LayoutParams(-1,0,1));
        FrameLayout ring = new FrameLayout(c);
        ring.setBackground(rounded(Color.WHITE,110,4,0xffffb66c));
        body.addView(ring, px(210), px(210));
        View face;
        if (photo != null) {
            ImageView pic = new ImageView(c);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            pic.setImageBitmap(photo);
            face = pic;
        } else {
            TextView initial = label(name.isEmpty() ? "家" : name.substring(0,name.offsetByCodePoints(0,1)),100,0xff713211);
            initial.setGravity(Gravity.CENTER);
            face = initial;
        }
        face.setBackground(rounded(0xffffd69e,100,0,0));
        face.setClipToOutline(true);
        face.setContentDescription(name);
        ring.addView(face,new LayoutParams(px(192),px(192),Gravity.CENTER));
        LinearLayout copy = new LinearLayout(c);
        copy.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0,-2,1);
        cp.leftMargin = px(40);
        body.addView(copy,cp);
        int tint = type == 2 ? 0xffb33d00 : 0xff167441;
        String kind = new String[]{"微信语音","微信视频","普通电话"}[type];
        TextView channel = label(kind + (preview ? "  ·  预览" : ""),38,tint);
        Drawable glyph = c.getDrawable(type == 2 ? R.drawable.phone : R.drawable.wx).mutate();
        glyph.setTint(tint);
        glyph.setBounds(0,0,px(48),px(48));
        channel.setCompoundDrawables(glyph,null,null,null);
        channel.setCompoundDrawablePadding(px(12));
        copy.addView(channel,-1,px(62));
        TextView caller = label(name + "来电话了",82,0xff402117);
        caller.setMaxLines(name.codePointCount(0,name.length()) > 6 ? 2 : 1);
        caller.setAutoSizeTextTypeUniformWithConfiguration(px(20),px(82),Math.max(1,px(1)),TypedValue.COMPLEX_UNIT_PX);
        caller.setEllipsize(android.text.TextUtils.TruncateAt.END);
        copy.addView(caller,-1,px(128));
        TextView prompt = label("请拿起手机接听",46,Color.WHITE);
        prompt.setGravity(Gravity.CENTER);
        GradientDrawable stripe = rounded(0xffc64500,0,0,0);
        float r = px(43);
        stripe.setCornerRadii(new float[]{0,0,0,0,r,r,r,r});
        prompt.setBackground(stripe);
        card.addView(prompt,-1,px(92));
    }
}

