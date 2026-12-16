package com.emsi.decomind;

import android.view.View;
import android.view.ViewTreeObserver;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/** Maintient les écrans sous la barre d’action et dans la zone visible de la fenêtre. */
public abstract class DecoActivity extends AppCompatActivity {

    @Override
    public void setContentView(int layoutResId) {
        super.setContentView(layoutResId);
        View content = findViewById(android.R.id.content);
        View decor = getWindow().getDecorView();
        View actionBar = findViewById(androidx.appcompat.R.id.action_bar_container);
        int[] contentLocation = new int[2];
        int[] barLocation = new int[2];

        ViewTreeObserver.OnGlobalLayoutListener updatePadding = () -> {
            WindowInsetsCompat windowInsets = ViewCompat.getRootWindowInsets(decor);
            Insets insets = windowInsets == null ? Insets.NONE : windowInsets.getInsets(
                    WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
            content.getLocationInWindow(contentLocation);
            int topBoundary = insets.top;
            if (actionBar != null && actionBar.isShown()) {
                actionBar.getLocationInWindow(barLocation);
                topBoundary = Math.max(topBoundary, barLocation[1] + actionBar.getHeight());
            }

            int left = Math.max(0, insets.left - contentLocation[0]);
            int top = Math.max(0, topBoundary - contentLocation[1]);
            int right = Math.max(0, contentLocation[0] + content.getWidth()
                    - (decor.getWidth() - insets.right));
            int bottom = Math.max(0, contentLocation[1] + content.getHeight()
                    - (decor.getHeight() - insets.bottom));
            if (content.getPaddingLeft() != left || content.getPaddingTop() != top
                    || content.getPaddingRight() != right || content.getPaddingBottom() != bottom) {
                content.setPadding(left, top, right, bottom);
            }
        };
        content.getViewTreeObserver().addOnGlobalLayoutListener(updatePadding);
    }
}
