package org.guitargirlresuscitation.memorial;

import java.net.*;
import java.util.*;
import java.io.IOException;

/** Restrict legacy Java SDK HTTP clients in this app. Unity uses its own local dispatcher. */
final class LegacyNetworkPolicy extends ProxySelector {
    private final URI allowed;
    private final ProxySelector platform;

    private LegacyNetworkPolicy(String origin, ProxySelector platform) {
        allowed = origin == null ? null : URI.create(origin);
        this.platform = platform;
    }

    static synchronized void install(String origin) {
        ProxySelector current = ProxySelector.getDefault();
        if (!(current instanceof LegacyNetworkPolicy)) {
            ProxySelector.setDefault(new LegacyNetworkPolicy(origin, current));
        }
    }

    private static int httpsPort(URI uri) {
        return uri.getPort() == -1 ? 443 : uri.getPort();
    }

    @Override public List<Proxy> select(URI uri) {
        String scheme = uri.getScheme();
        if (("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) &&
                (allowed == null || !"https".equalsIgnoreCase(scheme)
                || !allowed.getHost().equalsIgnoreCase(uri.getHost())
                || httpsPort(allowed) != httpsPort(uri))) {
            throw new SecurityException("Offline game: legacy network request disabled");
        }
        return platform == null ? Collections.singletonList(Proxy.NO_PROXY) : platform.select(uri);
    }

    @Override public void connectFailed(URI uri, SocketAddress address, IOException error) {
        if (platform != null)
            platform.connectFailed(uri, address, error);
    }
}
