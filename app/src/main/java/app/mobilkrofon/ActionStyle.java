package app.mobilkrofon;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;

final class ActionStyle {
    static void apply(View view) {
        apply(view, 0xff242629, 0xff55595e);
    }

    static void apply(View view, int fill, int edge) {
        float dp = view.getResources().getDisplayMetrics().density;
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(6 * dp);
        shape.setColor(new ColorStateList(new int[][] { {-android.R.attr.state_enabled}, {} },
                new int[] { 0xff393b3e, fill }));
        shape.setStroke(Math.max(1, Math.round(dp)), new ColorStateList(
                new int[][] { {android.R.attr.state_focused}, {} }, new int[] { 0xfff6f5f0, edge }));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(0x38ffffff), shape, null));
    }
}
