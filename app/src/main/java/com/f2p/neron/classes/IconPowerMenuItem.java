package com.f2p.neron.classes;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.appcompat.content.res.AppCompatResources;

import com.f2p.neron.R;
import com.skydoves.powermenu.MenuBaseAdapter;

public class IconPowerMenuItem {
    private Integer icon;
    private String title;
    private boolean isDestructive;

    public IconPowerMenuItem(String title, Integer icon) {
        this.title = title;
        this.icon = icon;
        this.isDestructive = false;
    }

    public IconPowerMenuItem(String title, Integer icon, boolean isDestructive) {
        this.title = title;
        this.icon = icon;
        this.isDestructive = isDestructive;
    }

    public Integer getIcon() {
        return icon;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public void setIcon(Integer icon) {
        this.icon = icon;
    }

    public boolean isDestructive() {
        return isDestructive;
    }

    public static class IconMenuAdapter extends MenuBaseAdapter<IconPowerMenuItem> {

        @Override
        public View getView(int index, View view, ViewGroup viewGroup) {
            final Context context = viewGroup.getContext();

            if(view == null) {
                LayoutInflater inflater = (LayoutInflater) context.getSystemService(Context.LAYOUT_INFLATER_SERVICE);
                view = inflater.inflate(R.layout.power_menu_view, viewGroup, false);
            }

            IconPowerMenuItem item = (IconPowerMenuItem) getItem(index);
            final TextView title = view.findViewById(R.id.title);
            title.setText(item.getTitle());
            boolean dark = (context.getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            int foreground = item.isDestructive() ? 0xffed0505 : (dark ? Color.WHITE : Color.BLACK);
            title.setBackgroundColor(dark ? 0xff262525 : Color.WHITE);
            title.setTextColor(foreground);
            Drawable icon = AppCompatResources.getDrawable(context, item.getIcon()).mutate();
            int size = Math.round(20 * context.getResources().getDisplayMetrics().density);
            icon.setBounds(0, 0, size, size);
            icon.setTint(foreground);
            title.setCompoundDrawablesRelative(null, null, icon, null);
            return super.getView(index, view, viewGroup);
        }
    }
}
