package org.praxisplatform.uischema.openapi;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslBundles;
import org.springframework.core.env.Environment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.util.StringUtils;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509ExtendedTrustManager;
import javax.net.ssl.X509TrustManager;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.util.Collection;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Builds an {@link SSLContext} that preserves standard JVM TLS verification for all non-loopback
 * hosts while trusting the host's own configured {@code server.ssl.*} certificates on loopback
 * connections (for example, local self-signed or {@code CN=localhost} certificates accessed via
 * {@code 127.0.0.1}). Never acts as a trust-all manager.
 */
public final class OpenApiLoopbackTlsSupport {

    private OpenApiLoopbackTlsSupport() {
    }

    public static SSLContext buildLoopbackSslContext(
            Environment environment,
            ResourceLoader resourceLoader,
            ObjectProvider<SslBundles> sslBundlesProvider
    ) {
        SslBundles sslBundles = sslBundlesProvider != null ? sslBundlesProvider.getIfAvailable() : null;
        return buildLoopbackSslContext(environment, resourceLoader, sslBundles);
    }

    public static SSLContext buildLoopbackSslContext(
            Environment environment,
            ResourceLoader resourceLoader,
            SslBundles sslBundles
    ) {
        if (!isLocalSslEnabled(environment)) {
            return null;
        }
        Set<X509Certificate> pinnedCertificates = collectLocalServerCertificates(environment, resourceLoader, sslBundles);
        if (pinnedCertificates.isEmpty()) {
            return null;
        }
        try {
            X509ExtendedTrustManager defaultTrustManager = createDefaultTrustManager();
            X509TrustManager localTrustManager = createPinnedTrustManager(pinnedCertificates);
            String configuredLoopbackAddress = normalizeConfiguredLoopbackAddress(
                    environment.getProperty("server.address"));
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(
                    null,
                    new TrustManager[] {
                            new LoopbackPinningTrustManager(
                                    defaultTrustManager,
                                    localTrustManager,
                                    Set.copyOf(pinnedCertificates),
                                    configuredLoopbackAddress
                            )
                    },
                    null
            );
            return sslContext;
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to initialize local loopback TLS trust context", ex);
        }
    }

    private static boolean isLocalSslEnabled(Environment env) {
        if (env == null) {
            return false;
        }
        String explicitSsl = env.getProperty("server.ssl.enabled");
        if (StringUtils.hasText(explicitSsl)) {
            return Boolean.parseBoolean(explicitSsl.trim());
        }
        return StringUtils.hasText(env.getProperty("server.ssl.key-store"))
                || StringUtils.hasText(env.getProperty("server.ssl.bundle"))
                || StringUtils.hasText(env.getProperty("server.ssl.certificate"));
    }

    private static Set<X509Certificate> collectLocalServerCertificates(
            Environment env,
            ResourceLoader resourceLoader,
            SslBundles sslBundles
    ) {
        Set<X509Certificate> certs = new LinkedHashSet<>();

        String bundleName = env.getProperty("server.ssl.bundle");
        if (StringUtils.hasText(bundleName) && sslBundles != null) {
            try {
                SslBundle bundle = sslBundles.getBundle(bundleName.trim());
                if (bundle != null && bundle.getStores() != null) {
                    extractKeyStoreCertificates(bundle.getStores().getKeyStore(), certs);
                    extractKeyStoreCertificates(bundle.getStores().getTrustStore(), certs);
                }
            } catch (Exception ignored) {
                // Fall back to explicit server.ssl.* properties if bundle cannot be inspected.
            }
        }

        loadKeyStoreFromProperties(
                env.getProperty("server.ssl.key-store"),
                env.getProperty("server.ssl.key-store-password"),
                env.getProperty("server.ssl.key-store-type"),
                env.getProperty("server.ssl.key-store-provider"),
                resourceLoader,
                certs
        );
        loadKeyStoreFromProperties(
                env.getProperty("server.ssl.trust-store"),
                env.getProperty("server.ssl.trust-store-password"),
                env.getProperty("server.ssl.trust-store-type"),
                env.getProperty("server.ssl.trust-store-provider"),
                resourceLoader,
                certs
        );
        loadPemCertificates(env.getProperty("server.ssl.certificate"), resourceLoader, certs);
        loadPemCertificates(env.getProperty("server.ssl.trust-certificate"), resourceLoader, certs);

        return certs;
    }

    private static void loadKeyStoreFromProperties(
            String location,
            String password,
            String type,
            String provider,
            ResourceLoader resourceLoader,
            Set<X509Certificate> target
    ) {
        if (!StringUtils.hasText(location) || resourceLoader == null) {
            return;
        }
        try {
            Resource resource = resourceLoader.getResource(location.trim());
            if (!resource.exists()) {
                return;
            }
            String storeType = StringUtils.hasText(type) ? type.trim() : KeyStore.getDefaultType();
            KeyStore keyStore = StringUtils.hasText(provider)
                    ? KeyStore.getInstance(storeType, provider.trim())
                    : KeyStore.getInstance(storeType);
            char[] storePassword = password != null ? password.toCharArray() : new char[0];
            try (InputStream is = resource.getInputStream()) {
                keyStore.load(is, storePassword);
            }
            extractKeyStoreCertificates(keyStore, target);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to load local SSL store from " + location, ex);
        }
    }

    private static void loadPemCertificates(
            String location,
            ResourceLoader resourceLoader,
            Set<X509Certificate> target
    ) {
        if (!StringUtils.hasText(location) || resourceLoader == null) {
            return;
        }
        try {
            Resource resource = resourceLoader.getResource(location.trim());
            if (!resource.exists()) {
                return;
            }
            CertificateFactory factory = CertificateFactory.getInstance("X.509");
            try (InputStream is = resource.getInputStream()) {
                Collection<? extends Certificate> generated = factory.generateCertificates(is);
                for (Certificate cert : generated) {
                    if (cert instanceof X509Certificate x509) {
                        target.add(x509);
                    }
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to load local SSL certificate from " + location, ex);
        }
    }

    private static void extractKeyStoreCertificates(KeyStore keyStore, Set<X509Certificate> target) throws Exception {
        if (keyStore == null) {
            return;
        }
        Enumeration<String> aliases = keyStore.aliases();
        while (aliases.hasMoreElements()) {
            String alias = aliases.nextElement();
            Certificate[] chain = keyStore.getCertificateChain(alias);
            if (chain != null) {
                for (Certificate cert : chain) {
                    if (cert instanceof X509Certificate x509) {
                        target.add(x509);
                    }
                }
            }
            Certificate cert = keyStore.getCertificate(alias);
            if (cert instanceof X509Certificate x509) {
                target.add(x509);
            }
        }
    }

    private static X509ExtendedTrustManager createDefaultTrustManager() throws Exception {
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init((KeyStore) null);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509ExtendedTrustManager extended) {
                return extended;
            }
        }
        throw new IllegalStateException("Default X509ExtendedTrustManager is unavailable");
    }

    private static X509TrustManager createPinnedTrustManager(Set<X509Certificate> pinnedCertificates) throws Exception {
        KeyStore trustStore = KeyStore.getInstance(KeyStore.getDefaultType());
        trustStore.load(null, null);
        int index = 0;
        for (X509Certificate cert : pinnedCertificates) {
            trustStore.setCertificateEntry("praxis-local-" + index++, cert);
        }
        TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        tmf.init(trustStore);
        for (TrustManager tm : tmf.getTrustManagers()) {
            if (tm instanceof X509TrustManager x509) {
                return x509;
            }
        }
        throw new IllegalStateException("Pinned X509TrustManager is unavailable");
    }

    private static String normalizeConfiguredLoopbackAddress(String address) {
        if (!StringUtils.hasText(address)) {
            return null;
        }
        String trimmed = stripBrackets(address.trim());
        try {
            InetAddress parsed = InetAddress.getByName(trimmed);
            return parsed.isLoopbackAddress() ? parsed.getHostAddress() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String stripBrackets(String host) {
        if (host.startsWith("[") && host.endsWith("]") && host.length() > 2) {
            return host.substring(1, host.length() - 1);
        }
        return host;
    }

    public static boolean isLoopbackHost(String rawHost, String configuredLoopbackAddress) {
        if (!StringUtils.hasText(rawHost)) {
            return false;
        }
        String host = stripBrackets(rawHost.trim()).toLowerCase(Locale.ROOT);
        if ("localhost".equals(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "0:0:0:0:0:0:0:1".equals(host)
                || isIpv4LoopbackLiteral(host)) {
            return true;
        }
        return configuredLoopbackAddress != null && configuredLoopbackAddress.equalsIgnoreCase(host);
    }

    private static boolean isIpv4LoopbackLiteral(String host) {
        if (host == null || host.length() < 7 || host.length() > 15) {
            return false;
        }
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3) {
                return false;
            }
            int octet = 0;
            for (int c = 0; c < part.length(); c++) {
                char ch = part.charAt(c);
                if (ch < '0' || ch > '9') {
                    return false;
                }
                octet = octet * 10 + (ch - '0');
            }
            if (octet > 255) {
                return false;
            }
            if (i == 0 && octet != 127) {
                return false;
            }
        }
        return true;
    }

    private static final class LoopbackPinningTrustManager extends X509ExtendedTrustManager {
        private final X509ExtendedTrustManager defaultTrustManager;
        private final X509TrustManager localTrustManager;
        private final Set<X509Certificate> pinnedCertificates;
        private final String configuredLoopbackAddress;

        private LoopbackPinningTrustManager(
                X509ExtendedTrustManager defaultTrustManager,
                X509TrustManager localTrustManager,
                Set<X509Certificate> pinnedCertificates,
                String configuredLoopbackAddress
        ) {
            this.defaultTrustManager = defaultTrustManager;
            this.localTrustManager = localTrustManager;
            this.pinnedCertificates = pinnedCertificates;
            this.configuredLoopbackAddress = configuredLoopbackAddress;
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            defaultTrustManager.checkClientTrusted(chain, authType);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            defaultTrustManager.checkClientTrusted(chain, authType, socket);
        }

        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            defaultTrustManager.checkClientTrusted(chain, authType, engine);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            defaultTrustManager.checkServerTrusted(chain, authType);
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) throws CertificateException {
            try {
                defaultTrustManager.checkServerTrusted(chain, authType, socket);
            } catch (CertificateException defaultFailure) {
                String peerHost = extractSocketHost(socket);
                verifyPinnedLoopback(chain, authType, peerHost, defaultFailure);
            }
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine)
                throws CertificateException {
            try {
                defaultTrustManager.checkServerTrusted(chain, authType, engine);
            } catch (CertificateException defaultFailure) {
                String peerHost = engine != null ? engine.getPeerHost() : null;
                verifyPinnedLoopback(chain, authType, peerHost, defaultFailure);
            }
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return defaultTrustManager.getAcceptedIssuers();
        }

        private void verifyPinnedLoopback(
                X509Certificate[] chain,
                String authType,
                String peerHost,
                CertificateException defaultFailure
        ) throws CertificateException {
            if (!isLoopbackPeer(peerHost) || chain == null || chain.length == 0) {
                throw defaultFailure;
            }
            chain[0].checkValidity();
            if (pinnedCertificates.contains(chain[0])) {
                return;
            }
            try {
                localTrustManager.checkServerTrusted(chain, authType);
            } catch (CertificateException localFailure) {
                defaultFailure.addSuppressed(localFailure);
                throw defaultFailure;
            }
        }

        private boolean isLoopbackPeer(String rawHost) {
            return isLoopbackHost(rawHost, configuredLoopbackAddress);
        }

        private static String extractSocketHost(Socket socket) {
            if (socket == null) {
                return null;
            }
            if (socket.getRemoteSocketAddress() instanceof InetSocketAddress inet) {
                return inet.getHostString();
            }
            return socket.getInetAddress() != null ? socket.getInetAddress().getHostAddress() : null;
        }
    }
}
