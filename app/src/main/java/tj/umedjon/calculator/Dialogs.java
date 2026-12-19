package tj.umedjon.calculator;

import android.app.AlertDialog;
import android.graphics.drawable.GradientDrawable;

/**
 * Rounded, theme-coloured dialog window backgrounds. AOSP Material dialogs are
 * grey in dark mode, which does not match the calculator's green/orange
 * palettes, so every dialog of the app is given the active theme's surface
 * colour and the same corner radius as the cards on the main screen.
 */
final class Dialogs {
    private Dialogs() {}

    static AlertDialog apply(AlertDialog dialog, int surfaceColor, int radiusPx) {
        if (dialog == null) return null;
        android.view.Window window = dialog.getWindow();
        if (window != null) {
            GradientDrawable background = new GradientDrawable();
            background.setColor(surfaceColor);
            background.setCornerRadius(radiusPx);
            window.setBackgroundDrawable(background);
        }
        return dialog;
    }
}
