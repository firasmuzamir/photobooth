package com.photobooth.service;

import com.photobooth.config.PhotoboothProperties;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.SocketException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Builds every URL that a guest's phone will open.
 *
 * This exists so the single most important rule in this project lives in
 * exactly one place: these URLs are opened by a *different device*, so they
 * must use the LAN address from photobooth.public-host and never localhost.
 * Anything that hardcodes a host somewhere else is a bug waiting to happen at
 * the event.
 */
@Service
public class LanUrlService {

    /**
     * Mirrors server.port in application.properties. A constant rather than a
     * config property because the booth is a fixed-port appliance — but if you
     * ever change server.port, change this too.
     */
    private static final int PORT = 8080;

    private static final Logger log = LoggerFactory.getLogger(LanUrlService.class);

    private final String publicHost;
    private final String baseUrl;

    public LanUrlService(PhotoboothProperties props) {
        this.publicHost = props.publicHost();
        this.baseUrl = "http://" + publicHost + ":" + PORT;
    }

    /**
     * Shout the guest URL at startup, and check it against this machine's real
     * addresses.
     *
     * This exists because a wrong public-host is the one failure the system
     * cannot detect at runtime: every endpoint keeps returning 200, the kiosk
     * renders a perfect QR, and guests' phones simply cannot reach it. Better
     * to be told at boot than to find out with a queue of people waiting.
     */
    @PostConstruct
    void announce() {
        log.info("Guests will be sent to {}", guestApp());

        InetAddress host = parse(publicHost);
        if (host != null && host.isLoopbackAddress()) {
            log.warn("photobooth.public-host is a loopback address ({}) — this booth is reachable "
                    + "ONLY from this machine. Guest phones will fail to load the page. "
                    + "Set it to this machine's LAN IP.", publicHost);
            return;
        }

        List<String> localAddresses = localIpv4Addresses();
        if (localAddresses.isEmpty()) {
            log.warn("Could not enumerate local network addresses — verify {} is correct by hand", publicHost);
        } else if (!localAddresses.contains(publicHost)) {
            log.warn("photobooth.public-host is {}, which is NOT one of this machine's addresses {}. "
                    + "If the network changed, restart with the correct host or guests will scan a dead QR.",
                    publicHost, localAddresses);
        } else {
            log.info("public-host {} matches a live network interface", publicHost);
        }
    }

    private static InetAddress parse(String host) {
        try {
            return InetAddress.getByName(host);
        } catch (Exception e) {
            // A hostname that does not resolve is not fatal here — it may still
            // resolve on the guests' side via mDNS. Just skip the check.
            return null;
        }
    }

    /** Every non-loopback IPv4 address currently bound to an up interface. */
    private static List<String> localIpv4Addresses() {
        List<String> addresses = new ArrayList<>();
        try {
            for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!nic.isUp() || nic.isLoopback()) {
                    continue;
                }
                for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        addresses.add(address.getHostAddress());
                    }
                }
            }
        } catch (SocketException e) {
            log.debug("Could not list network interfaces", e);
        }
        return addresses;
    }

    /** Where the Kiosk's "scan to start" QR sends a guest. */
    public String guestApp() {
        return baseUrl + "/";
    }

    /** Inline image, for the Kiosk's &lt;img&gt; tag. */
    public String photo(String photoId) {
        return baseUrl + "/photo/" + photoId;
    }

    /**
     * Attachment download, for the QR the guest scans. Deliberately different
     * from {@link #photo}: scanning should hand over a file, not open a picture
     * the guest then has to long-press to save.
     */
    public String photoDownload(String photoId) {
        return photo(photoId) + "/download";
    }
}
