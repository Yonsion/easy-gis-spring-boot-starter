package com.yonsion.easygis.security;

import com.yonsion.easygis.model.GisFormat;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 安全防线配置模型。所有内置安全校验默认均为关闭（false），供宿主应用按需开启。
 */
public class SecurityProperties {

    private boolean urlSsrfEnabled = false;
    private Set<String> allowedSchemes = new LinkedHashSet<>(List.of("http", "https"));
    private boolean blockPrivateNetworks = true;
    private Set<String> allowedHosts = new LinkedHashSet<>();

    private boolean filePolicyEnabled = false;
    private long maxFileSizeBytes = 500L * 1024 * 1024;
    private Set<GisFormat> allowedFormats = new LinkedHashSet<>();
    private Set<String> allowedExtensions = new LinkedHashSet<>();

    private boolean zipGuardEnabled = false;
    private double maxCompressionRatio = 100.0;
    private long maxUncompressedSizeBytes = 2L * 1024 * 1024 * 1024;
    private int maxZipEntryCount = 10_000;

    private boolean diskQuotaEnabled = false;
    private long maxTempDirBytes = 5L * 1024 * 1024 * 1024;
    private long minFreeDiskBytes = 1024L * 1024 * 1024;

    public boolean isUrlSsrfEnabled() {
        return urlSsrfEnabled;
    }

    public void setUrlSsrfEnabled(boolean urlSsrfEnabled) {
        this.urlSsrfEnabled = urlSsrfEnabled;
    }

    public Set<String> getAllowedSchemes() {
        return allowedSchemes;
    }

    public void setAllowedSchemes(Set<String> allowedSchemes) {
        this.allowedSchemes = allowedSchemes != null ? new LinkedHashSet<>(allowedSchemes) : new LinkedHashSet<>();
    }

    public boolean isBlockPrivateNetworks() {
        return blockPrivateNetworks;
    }

    public void setBlockPrivateNetworks(boolean blockPrivateNetworks) {
        this.blockPrivateNetworks = blockPrivateNetworks;
    }

    public Set<String> getAllowedHosts() {
        return allowedHosts;
    }

    public void setAllowedHosts(Set<String> allowedHosts) {
        this.allowedHosts = allowedHosts != null ? new LinkedHashSet<>(allowedHosts) : new LinkedHashSet<>();
    }

    public boolean isFilePolicyEnabled() {
        return filePolicyEnabled;
    }

    public void setFilePolicyEnabled(boolean filePolicyEnabled) {
        this.filePolicyEnabled = filePolicyEnabled;
    }

    public long getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public void setMaxFileSizeBytes(long maxFileSizeBytes) {
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public Set<GisFormat> getAllowedFormats() {
        return allowedFormats;
    }

    public void setAllowedFormats(Set<GisFormat> allowedFormats) {
        this.allowedFormats = allowedFormats != null ? new LinkedHashSet<>(allowedFormats) : new LinkedHashSet<>();
    }

    public Set<String> getAllowedExtensions() {
        return allowedExtensions;
    }

    public void setAllowedExtensions(Set<String> allowedExtensions) {
        this.allowedExtensions = allowedExtensions != null ? new LinkedHashSet<>(allowedExtensions) : new LinkedHashSet<>();
    }

    public boolean isZipGuardEnabled() {
        return zipGuardEnabled;
    }

    public void setZipGuardEnabled(boolean zipGuardEnabled) {
        this.zipGuardEnabled = zipGuardEnabled;
    }

    public double getMaxCompressionRatio() {
        return maxCompressionRatio;
    }

    public void setMaxCompressionRatio(double maxCompressionRatio) {
        this.maxCompressionRatio = maxCompressionRatio;
    }

    public long getMaxUncompressedSizeBytes() {
        return maxUncompressedSizeBytes;
    }

    public void setMaxUncompressedSizeBytes(long maxUncompressedSizeBytes) {
        this.maxUncompressedSizeBytes = maxUncompressedSizeBytes;
    }

    public int getMaxZipEntryCount() {
        return maxZipEntryCount;
    }

    public void setMaxZipEntryCount(int maxZipEntryCount) {
        this.maxZipEntryCount = maxZipEntryCount;
    }

    public boolean isDiskQuotaEnabled() {
        return diskQuotaEnabled;
    }

    public void setDiskQuotaEnabled(boolean diskQuotaEnabled) {
        this.diskQuotaEnabled = diskQuotaEnabled;
    }

    public long getMaxTempDirBytes() {
        return maxTempDirBytes;
    }

    public void setMaxTempDirBytes(long maxTempDirBytes) {
        this.maxTempDirBytes = maxTempDirBytes;
    }

    public long getMinFreeDiskBytes() {
        return minFreeDiskBytes;
    }

    public void setMinFreeDiskBytes(long minFreeDiskBytes) {
        this.minFreeDiskBytes = minFreeDiskBytes;
    }

    public List<SecurityInterceptor> buildDefaultInterceptors() {
        List<SecurityInterceptor> list = new ArrayList<>();
        list.add(new UrlSsrfSecurityInterceptor(this));
        list.add(new FilePolicySecurityInterceptor(this));
        list.add(new ZipBombSecurityInterceptor(this));
        list.add(new DiskQuotaSecurityInterceptor(this));
        return list;
    }
}
