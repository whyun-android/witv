package com.whyun.witv.ui;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.whyun.witv.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, qualifiers = "land-w960dp-h540dp")
public class AppSwitcherDialogTest {
    private ActivityController<Activity> controller;
    private Activity activity;
    private Dialog dialog;

    @Before
    public void setup() {
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
    }

    @After
    public void teardown() {
        if (dialog != null && dialog.isShowing()) {
            dialog.dismiss();
        }
        controller.pause().stop().destroy();
    }

    private LauncherHelper.AppEntry entry(String label, String packageName) {
        return new LauncherHelper.AppEntry(label, new ComponentName(packageName, "Main"), null);
    }

    private RecyclerView layoutGrid() {
        RecyclerView grid = dialog.findViewById(R.id.app_switcher_grid);
        shadowOf(Looper.getMainLooper()).idle();
        grid.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(380, View.MeasureSpec.EXACTLY));
        grid.layout(0, 0, 800, 380);
        return grid;
    }

    @Test
    public void groupedGridUsesFiveColumnsAndKeepsConfigurationSeparate() {
        dialog = AppSwitcherDialog.show(activity,
                Arrays.asList(entry("Home 1", "test.home1"), entry("Home 2", "test.home2")),
                Arrays.asList(entry("A", "test.a"), entry("B", "test.b"), entry("C", "test.c"),
                        entry("D", "test.d"), entry("E", "test.e"), entry("F", "test.f")));
        RecyclerView grid = layoutGrid();
        GridLayoutManager layout = (GridLayoutManager) grid.getLayoutManager();
        assertNotNull(layout);
        assertEquals(5, layout.getSpanCount());
        assertEquals(10, grid.getAdapter().getItemCount());
        assertEquals(5, layout.getSpanSizeLookup().getSpanSize(0));
        assertEquals(5, layout.getSpanSizeLookup().getSpanSize(3));
        assertEquals(1, layout.getSpanSizeLookup().getSpanSize(4));
        assertEquals(0, layout.getSpanSizeLookup().getSpanIndex(4, 5));
        assertEquals(0, layout.getSpanSizeLookup().getSpanIndex(9, 5));
        View header = grid.findViewHolderForAdapterPosition(0).itemView;
        assertFalse(header.isFocusable());
        View first = grid.findViewHolderForAdapterPosition(1).itemView;
        assertTrue(first.isFocusable());
        assertEquals("Home 1", ((TextView) first.findViewById(R.id.app_label)).getText().toString());
        assertTrue(dialog.findViewById(R.id.app_switcher_change_default_button).isFocusable());

        assertEquals(0, dialog.getWindow().getAttributes().flags
                & WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        assertEquals(1f, dialog.getWindow().getAttributes().alpha, 0.001f);
    }

    @Test
    public void choosingAppLaunchesExactlyThatComponentAndClosesDialog() {
        LauncherHelper.AppEntry app = entry("Video", "test.video");
        dialog = AppSwitcherDialog.show(activity, Collections.emptyList(), Collections.singletonList(app));
        RecyclerView grid = layoutGrid();
        assertEquals(2, grid.getAdapter().getItemCount());
        View card = grid.findViewHolderForAdapterPosition(1).itemView;
        card.requestFocus();
        // Moving focus alone must not launch the app.
        assertNull(shadowOf(activity).getNextStartedActivity());
        assertTrue(card.performClick());
        Intent launched = shadowOf(activity).getNextStartedActivity();
        assertNotNull(launched);
        assertEquals(app.component, launched.getComponent());
        assertFalse(dialog.isShowing());
    }

    @Test
    public void firstRowUpAndSettingsDownReturnFocusWithoutLaunching() {
        dialog = AppSwitcherDialog.show(activity, Collections.emptyList(),
                Arrays.asList(entry("A", "test.a"), entry("B", "test.b")));
        RecyclerView grid = layoutGrid();
        View card = grid.findViewHolderForAdapterPosition(1).itemView;
        View button = dialog.findViewById(R.id.app_switcher_change_default_button);
        assertTrue(card.requestFocus());
        assertTrue(card.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_UP)));
        assertTrue(button.hasFocus());
        assertTrue(button.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)));
        assertTrue(card.hasFocus());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }

    @Test
    public void emptyListKeepsHomeSettingsAndBackDismissesWithoutLaunch() {
        dialog = AppSwitcherDialog.show(activity, Collections.emptyList(), Collections.emptyList());
        assertEquals(View.GONE, dialog.findViewById(R.id.app_switcher_grid).getVisibility());
        assertEquals(View.VISIBLE, dialog.findViewById(R.id.app_switcher_empty).getVisibility());
        assertTrue(dialog.findViewById(R.id.app_switcher_change_default_button).hasFocus());
        dialog.onBackPressed();
        assertFalse(dialog.isShowing());
        assertNull(shadowOf(activity).getNextStartedActivity());
    }
}
