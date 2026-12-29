package com.f2p.neron.classes.controllers;

import android.app.Application;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import com.f2p.neron.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class NavigationActivityTest {
    public static class Host extends NavigationActivity {
        @Override protected void onCreate(Bundle state) {
            setTheme(R.style.AppTheme);
            super.onCreate(state);
            if (currentScreen() == null) setRoot(new Screen());
        }

        @Override public void onFinish() {}
    }

    public static class Screen extends UniversalFragment {
        boolean visible;
        boolean history;

        @Override public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle state) {
            return new View(requireContext());
        }

        @Override public void active(Boolean status) { visible = status; }

        @Override public boolean handleBackPressed() {
            if (!history) return false;
            history = false;
            return true;
        }
    }

    private ActivityController<Host> controller;
    private Host host;
    private Screen root;

    @Before public void setup() {
        controller = Robolectric.buildActivity(Host.class).setup();
        host = controller.get();
        root = (Screen) host.currentScreen();
    }

    @After public void teardown() {
        controller.pause().stop().destroy();
    }

    @Test public void backGoesThroughPageHistoryThenRevealsTheSameChatView() {
        View original = root.requireView();
        Screen page = new Screen();
        page.history = true;
        host.push(page, "page");
        host.push(new Screen(), "page");
        assertEquals(1, host.getSupportFragmentManager().getBackStackEntryCount());
        assertFalse(root.visible);
        assertTrue(page.visible);
        host.getOnBackPressedDispatcher().onBackPressed();
        assertSame(page, host.currentScreen());
        assertFalse(page.history);
        host.getOnBackPressedDispatcher().onBackPressed();
        assertSame(root, host.currentScreen());
        assertSame(original, root.requireView());
        assertTrue(root.visible);
        assertFalse(page.visible);
        host.getOnBackPressedDispatcher().onBackPressed();
        assertTrue(host.isFinishing());
    }

    @Test public void deepLinkClearsAllOverlaysAndIgnoresLateClose() {
        Screen page = new Screen();
        host.push(page, "first");
        host.push(new Screen(), "second");
        host.closeScreen(page);
        assertEquals(2, host.getSupportFragmentManager().getBackStackEntryCount());
        host.returnToRoot();
        host.closeScreen(page);
        assertSame(root, host.currentScreen());
        assertFalse(host.isFinishing());
        assertEquals(0, host.getSupportFragmentManager().getBackStackEntryCount());
    }

    @Test public void manifestDisablesBackupAndDoesNotOfferUnsupportedTextSharing() {
        assertEquals(0, host.getApplicationInfo().flags & android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP);
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").setPackage(host.getPackageName());
        assertTrue(host.getPackageManager().queryIntentActivities(share, 0).isEmpty());
    }

    @Test @Config(application = com.f2p.neron.App.class)
    public void bottomSheetRestoresUrlAndToolbarAfterRecreation() {
        String url = "https://example.test/page";
        for (boolean clean : new boolean[]{true, false}) {
            WebViewBottomFragment sheet = WebViewBottomFragment.newInstance(url, clean);
            sheet.showNow(host.getSupportFragmentManager(), url);
            controller.recreate();
            host = controller.get();
            WebViewBottomFragment restored = (WebViewBottomFragment)
                    host.getSupportFragmentManager().findFragmentByTag(url);
            assertNotSame(sheet, restored);
            assertEquals(url, org.robolectric.Shadows.shadowOf((android.webkit.WebView) restored.webView).getLastLoadedUrl());
            assertEquals(clean ? View.GONE : View.VISIBLE, restored.requireDialog().findViewById(R.id.bar).getVisibility());
            restored.dismissNow();
        }
    }

    @Test public void recreationReattachesExistingStackWithoutDuplicatingRoot() {
        host.push(new Screen(), "nested");
        controller.recreate();
        host = controller.get();
        assertEquals("nested", host.currentScreen().getTag());
        assertSame(host, host.currentScreen().navigation_controller);
        host.returnToRoot();
        assertEquals("root", host.currentScreen().getTag());
        assertEquals(1, host.getSupportFragmentManager().getFragments().size());
    }
}
