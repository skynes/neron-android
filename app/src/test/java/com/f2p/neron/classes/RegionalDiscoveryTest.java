package com.f2p.neron.classes;

import org.junit.Test;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class RegionalDiscoveryTest {
    @Test public void multipleDeadHostsAreSkippedUntilCooldownExpires() throws Exception {
        var global = List.of("live.invalid");
        var russian = List.of("dead.invalid", "blocked.invalid", "dead.invalid");
        var calls = new ArrayList<String>();
        var routes = RegionalDiscovery.discover((url, timeout) -> {
            if (url.endsWith("country")) return "{\"country\":\"RU\"}";
            calls.add(url);
            if (!url.contains("live.invalid")) throw new IOException();
            return "{\"version\":\"1\"}";
        }, "US", global, russian);
        assertEquals(global, routes);
        assertEquals(3, calls.size());
        assertEquals("live.invalid", RegionalDiscovery.order("CN", global, russian, System.nanoTime()).get(0));
        assertEquals("dead.invalid", RegionalDiscovery.order("CN", global, russian, Long.MAX_VALUE).get(0));
    }
    @Test public void cnFromSecondStaticaOverridesLocale() throws Exception {
        var calls = new ArrayList<String>();
        assertEquals("neron-ai.ru", RegionalDiscovery.select((url, timeout) -> {
            calls.add(url);
            if (url.startsWith("https://statica.me/")) throw new IOException();
            return url.endsWith("country") ? "{\"country\":\"CN\"}" : "{\"version\":\"1\"}";
        }, "US"));
        assertEquals(List.of("https://statica.me/ip?country", "https://ru.statica.me/ip?country",
                "https://neron-ai.ru/api/version"), calls);
    }

    @Test public void fallbackChainAndPortal() throws Exception {
        var calls = new ArrayList<String>();
        assertEquals("neron-ai.ru", RegionalDiscovery.select((url, timeout) -> {
            calls.add(url);
            if (url.contains("ipwho.is")) return "{\"success\":true,\"country_code\":\"US\"}";
            if (url.contains("neron-ai.ru")) return "{\"version\":\"1\"}";
            return "<html>";
        }, "RU"));
        assertEquals(List.of("https://statica.me/ip?country", "https://ru.statica.me/ip?country",
                "https://api.country.is/", "https://api.myip.com/", "https://ipwho.is/?fields=success,country_code",
                "https://neron.one/api/version", "https://neron-ai.ru/api/version"), calls);
    }

    @Test public void refusalDoesNotSwitchHosts() {
        var calls = new ArrayList<String>();
        assertThrows(RegionalDiscovery.Refused.class, () -> RegionalDiscovery.select((url, timeout) -> {
            if (url.endsWith("version")) calls.add(url);
            throw new RegionalDiscovery.Refused();
        }, "RU"));
        assertEquals(List.of("https://neron-ai.ru/api/version"), calls);
    }

    @Test public void invalidAnswersNeverBecomeHosts() throws Exception {
        assertNull(RegionalDiscovery.select((url, timeout) -> "{\"country\":\"other.invalid\",\"version\":2}", ""));
    }
}
