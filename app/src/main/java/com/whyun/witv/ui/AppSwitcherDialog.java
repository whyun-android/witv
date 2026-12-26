package com.whyun.witv.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.whyun.witv.R;

import java.util.ArrayList;
import java.util.List;

/** 播放画面之上的 TV 应用宫格：方向键选择，确定后才启动应用。 */
public final class AppSwitcherDialog {
    static final int COLUMNS = 5;

    private AppSwitcherDialog() {
    }

    private static final class Item {
        final String title;
        @Nullable final LauncherHelper.AppEntry app;

        Item(String title, @Nullable LauncherHelper.AppEntry app) {
            this.title = title;
            this.app = app;
        }

        boolean isHeader() {
            return app == null;
        }
    }

    public static Dialog show(Activity activity) {
        return show(activity, LauncherHelper.queryOtherHomes(activity),
                LauncherHelper.queryLaunchableApps(activity));
    }

    // 入口仍使用真实 PackageManager；测试可注入桌面和应用列表。
    static Dialog show(Activity activity, List<LauncherHelper.AppEntry> homes,
                       List<LauncherHelper.AppEntry> apps) {
        List<Item> items = new ArrayList<>();
        addSection(items, activity.getString(R.string.app_switcher_other_homes), homes);
        addSection(items, activity.getString(R.string.app_switcher_all_apps), apps);

        // 独立的深色样式与原切换弹窗一致，不改变 WiTV 其他弹窗的主题。
        Dialog dialog = new Dialog(activity, android.R.style.Theme_Material_Dialog_NoActionBar);
        dialog.setContentView(R.layout.dialog_app_switcher);
        dialog.setCanceledOnTouchOutside(true);
        View changeDefault = dialog.findViewById(R.id.app_switcher_change_default_button);
        RecyclerView grid = dialog.findViewById(R.id.app_switcher_grid);
        View empty = dialog.findViewById(R.id.app_switcher_empty);

        GridLayoutManager layout = new GridLayoutManager(activity, COLUMNS);
        layout.setSpanSizeLookup(new GridLayoutManager.SpanSizeLookup() {
            @Override
            public int getSpanSize(int position) {
                return items.get(position).isHeader() ? COLUMNS : 1;
            }
        });
        grid.setLayoutManager(layout);
        grid.setItemAnimator(null);
        grid.setHasFixedSize(true);
        grid.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            @Override
            public int getItemCount() {
                return items.size();
            }

            @Override
            public int getItemViewType(int position) {
                return items.get(position).isHeader() ? 0 : 1;
            }

            @NonNull
            @Override
            public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int type) {
                View view = LayoutInflater.from(parent.getContext()).inflate(
                        type == 0 ? R.layout.item_app_section : R.layout.item_app_entry,
                        parent, false);
                return new RecyclerView.ViewHolder(view) {};
            }

            @Override
            public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                Item item = items.get(position);
                if (item.isHeader()) {
                    ((TextView) holder.itemView).setText(item.title);
                    return;
                }
                View card = holder.itemView;
                TextView label = card.findViewById(R.id.app_label);
                ImageView icon = card.findViewById(R.id.app_icon);
                label.setText(item.title);
                card.setContentDescription(item.title);
                icon.setImageDrawable(item.app.icon != null ? item.app.icon
                        : activity.getPackageManager().getDefaultActivityIcon());
                card.setOnClickListener(v -> {
                    dialog.dismiss();
                    LauncherHelper.launch(activity, item.app.component);
                });
                // 首行向上进入固定设置按钮。其余方向由 GridLayoutManager
                // 处理（包含滚动和跨越分组标题），不会将标题当成焦点。
                card.setOnKeyListener((v, keyCode, event) -> {
                    int adapterPosition = holder.getBindingAdapterPosition();
                    if (keyCode == KeyEvent.KEYCODE_DPAD_UP
                            && event.getAction() == KeyEvent.ACTION_DOWN
                            && adapterPosition != RecyclerView.NO_POSITION
                            && layout.getSpanSizeLookup().getSpanGroupIndex(
                                    adapterPosition, COLUMNS) == 1) {
                        return changeDefault.requestFocus();
                    }
                    return false;
                });
            }
        });
        changeDefault.setOnClickListener(v -> {
            dialog.dismiss();
            LauncherHelper.requestChooseDefaultHome(activity);
        });
        if (items.isEmpty()) {
            grid.setVisibility(View.GONE);
            empty.setVisibility(View.VISIBLE);
        } else {
            // 标题占据整行，所以第一个实际应用始终位于下标 1。
            changeDefault.setOnKeyListener((v, keyCode, event) -> {
                if (keyCode != KeyEvent.KEYCODE_DPAD_DOWN
                        || event.getAction() != KeyEvent.ACTION_DOWN) {
                    return false;
                }
                if (!focusFirstApp(grid)) {
                    layout.scrollToPosition(0);
                    focusFirstAfterLayout(dialog, grid, changeDefault);
                }
                return true;
            });
        }

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            // 不给整窗设置 alpha，也不叠加系统 dim 层；仅面板背景半透明。
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setGravity(Gravity.CENTER);
            window.getDecorView().setSystemUiVisibility(
                    activity.getWindow().getDecorView().getSystemUiVisibility());
        }
        dialog.show();
        if (window != null) {
            View screen = activity.getWindow().getDecorView();
            int width = screen.getWidth() > 0 ? screen.getWidth()
                    : activity.getResources().getDisplayMetrics().widthPixels;
            int height = screen.getHeight() > 0 ? screen.getHeight()
                    : activity.getResources().getDisplayMetrics().heightPixels;
            window.setLayout(Math.round(width * 0.86f), Math.round(height * 0.86f));
        }
        // 首次显示优先聚焦应用而非设置。空列表时设置按钮仍可操作。
        changeDefault.requestFocus();
        if (!items.isEmpty()) {
            focusFirstAfterLayout(dialog, grid, changeDefault);
        }
        return dialog;
    }

    private static void focusFirstAfterLayout(Dialog dialog, RecyclerView grid, View from) {
        if (focusFirstApp(grid)) {
            return;
        }
        grid.getViewTreeObserver().addOnGlobalLayoutListener(
                new ViewTreeObserver.OnGlobalLayoutListener() {
                    @Override
                    public void onGlobalLayout() {
                        grid.getViewTreeObserver().removeOnGlobalLayoutListener(this);
                        if (dialog.isShowing() && from.hasFocus()) {
                            focusFirstApp(grid);
                        }
                    }
                });
    }

    private static boolean focusFirstApp(RecyclerView grid) {
        RecyclerView.ViewHolder first = grid.findViewHolderForAdapterPosition(1);
        return first != null && first.itemView.requestFocus();
    }

    private static void addSection(List<Item> items, String title,
                                   List<LauncherHelper.AppEntry> apps) {
        if (apps.isEmpty()) {
            return;
        }
        items.add(new Item(title, null));
        for (LauncherHelper.AppEntry app : apps) {
            items.add(new Item(app.label, app));
        }
    }
}
