package com.f2p.neron.classes;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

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
            final ImageView icon = view.findViewById(R.id.icon);
            icon.setImageResource(item.getIcon());
            final TextView title = view.findViewById(R.id.title);
            title.setText(item.getTitle());

            int nightModeFlags = context.getResources().getConfiguration().uiMode &
                    Configuration.UI_MODE_NIGHT_MASK;
            switch (nightModeFlags) {
                case Configuration.UI_MODE_NIGHT_YES:
                    view.findViewById(R.id.root_view).setBackgroundColor(Color.parseColor("#262525"));
                    icon.setColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN);
                    title.setTextColor(Color.WHITE);
                    break;
                case Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_UNDEFINED:
                    view.findViewById(R.id.root_view).setBackgroundColor(Color.WHITE);
                    icon.setColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN);
                    title.setTextColor(Color.BLACK);
                    break;
            }

            if (item.isDestructive()) {
                icon.setColorFilter(Color.parseColor("#ed0505"), PorterDuff.Mode.SRC_IN);
                title.setTextColor(Color.parseColor("#ed0505"));
            }
            return super.getView(index, view, viewGroup);
        }
    }
}
