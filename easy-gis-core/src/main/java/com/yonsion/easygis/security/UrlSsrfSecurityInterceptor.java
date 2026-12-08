package com.yonsion.easygis.security;

import com.yonsion.easygis.exception.GisSecurityException;
import com.yonsion.easygis.io.GisInputSource;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;

/**
 * URL 协议白名单与 SSRF 内网地址防护拦截器（默认关闭）。
 */
public class UrlSsrfSecurityInterceptor implements SecurityInterceptor {

    private final SecurityProperties properties;

    public UrlSsrfSecurityInterceptor(SecurityProperties properties) {
        this.properties = properties;
    }

    @Override
    public int order() {
        return -100;
    }

    @Override
    public void validateInputSource(GisInputSource source) {
        if (source != null && source.sourceUri().isPresent()) {
            validateUrl(source.sourceUri().get());
        }
    }

    @Override
    public void validateUrl(URI uri) {
        if (!properties.isUrlSsrfEnabled() || uri == null) {
            return;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (!properties.getAllowedSchemes().isEmpty() && !properties.getAllowedSchemes().contains(scheme)) {
            throw new GisSecurityException("SECURITY_URL_SCHEME", "Disallowed URL scheme: " + scheme);
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new GisSecurityException("SECURITY_URL_HOST", "URL host is missing: " + uri);
        }
        if (!properties.getAllowedHosts().isEmpty() && !properties.getAllowedHosts().contains(host)) {
            throw new GisSecurityException("SECURITY_URL_HOST", "URL host not in whitelist: " + host);
        }
        if (properties.isBlockPrivateNetworks()) {
            try {
                InetAddress[] addresses = InetAddress.getAllByName(host);
                for (InetAddress address : addresses) {
                    if (isRestrictedAddress(address)) {
                        throw new GisSecurityException("SECURITY_SSRF",
                                "Blocked SSRF target address " + address.getHostAddress() + " for host " + host);
                    }
                }
            } catch (UnknownHostException e) {
                throw new GisSecurityException("SECURITY_URL_DNS", "Failed to resolve host: " + host, e);
            }
        }
    }

    private boolean isRestrictedAddress(InetAddress address) {
        return address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress();
    }
}
