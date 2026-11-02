package com.sparrow.sdk.springboot.autoconfigure;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Sparrow SDK 配置属性（前缀: sparrow.sdk）
 *
 * <pre>{@code
 * sparrow:
 *   sdk:
 *     endpoint: http://sparrow-admin.default.svc.cluster.local:8080  # 调度中心内网地址
 *     access-key: my-service
 *     secret-key: change-me
 *     namespace-id: 1        # 当前业务默认命名空间；可通过 @SparrowDelay(namespaceId=...) 单条覆盖
 *     connect-timeout-ms: 3000
 *     read-timeout-ms: 8000
 * }</pre>
 */
@ConfigurationProperties(prefix = "sparrow.sdk")
public class SparrowSchedulerProperties {

    /**
     * Sparrow Scheduler 调度中心入口（HTTP）
     */
    private String endpoint = "http://localhost:8080";

    /**
     * 鉴权 accessKey（服务端开启 HMAC 签名时必填；否则可留空）
     */
    private String accessKey = "";

    /**
     * 鉴权 secretKey（不参与传输，仅本地计算签名）
     */
    private String secretKey = "";

    /**
     * 默认命名空间
     */
    private long namespaceId = 0L;

    /**
     * HTTP 连接超时（ms）
     */
    private int connectTimeoutMs = 3_000;

    /**
     * HTTP 读取超时（ms）
     */
    private int readTimeoutMs = 8_000;

    public String getEndpoint() { return endpoint; }
    public void setEndpoint(String endpoint) { this.endpoint = endpoint; }

    public String getAccessKey() { return accessKey; }
    public void setAccessKey(String accessKey) { this.accessKey = accessKey; }

    public String getSecretKey() { return secretKey; }
    public void setSecretKey(String secretKey) { this.secretKey = secretKey; }

    public long getNamespaceId() { return namespaceId; }
    public void setNamespaceId(long namespaceId) { this.namespaceId = namespaceId; }

    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }

    public int getReadTimeoutMs() { return readTimeoutMs; }
    public void setReadTimeoutMs(int readTimeoutMs) { this.readTimeoutMs = readTimeoutMs; }
}
