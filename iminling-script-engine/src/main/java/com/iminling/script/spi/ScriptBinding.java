package com.iminling.script.spi;

import java.util.*;

/** 业务范围到制品版本的映射，携带参数、可用密钥名和可访问主机。 */
public final class ScriptBinding {
    private final String artifactName;
    private final String artifactVersion;
    private final String params;
    private final Set<String> secrets;
    private final Set<String> allowedHosts;

    /**
     * @param params JSON 对象文本，可为 null
     */
    public ScriptBinding(
            String artifactName,
            String artifactVersion,
            String params,
            Collection<String> secrets,
            Collection<String> allowedHosts) {
        this.artifactName = Objects.requireNonNull(artifactName, "artifactName");
        this.artifactVersion = Objects.requireNonNull(artifactVersion, "artifactVersion");
        this.params = params;
        this.secrets = Set.copyOf(secrets);
        Set<String> hosts = new HashSet<>();
        allowedHosts.forEach(host -> hosts.add(host.toLowerCase(Locale.ROOT)));
        this.allowedHosts = Set.copyOf(hosts);
    }

    public ScriptBinding(String artifactName, String artifactVersion) {
        this(artifactName, artifactVersion, null, Set.of(), Set.of());
    }

    public String getArtifactName() {
        return artifactName;
    }

    public String getArtifactVersion() {
        return artifactVersion;
    }

    public String getParams() {
        return params;
    }

    public Set<String> getSecrets() {
        return secrets;
    }

    public Set<String> getAllowedHosts() {
        return allowedHosts;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof ScriptBinding that
                && artifactName.equals(that.artifactName)
                && artifactVersion.equals(that.artifactVersion)
                && Objects.equals(params, that.params)
                && secrets.equals(that.secrets)
                && allowedHosts.equals(that.allowedHosts);
    }

    @Override
    public int hashCode() {
        return Objects.hash(artifactName, artifactVersion, params, secrets, allowedHosts);
    }
}
