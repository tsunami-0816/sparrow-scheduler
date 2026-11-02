package com.sparrow.sdk.springboot.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.sdk.springboot.autoconfigure.SparrowSchedulerProperties;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/**
 * Sparrow Scheduler 延时消息编程式客户端
 * <p>
 * 能力：
 * <ul>
 *     <li>{@link #submitDelayMessage(String, long, java.util.concurrent.TimeUnit, Object, String, Long, String)} — 提交延时消息</li>
 *     <li>{@link #cancelDelayMessage(Long)} — 取消延时消息</li>
 *     <li>自动生成并传递 {@code X-Trace-Id}（UUID），便于链路追踪</li>
 *     <li>基于 {@code accessKey + secretKey} 的 HMAC-SHA256 签名（headers: X-Sparrow-Access-Key / X-Sparrow-Timestamp / X-Sparrow-Signature）</li>
 * </ul>
 * 该 Bean 由 {@code SparrowSchedulerAutoConfiguration} 自动装配。
 */
@SuppressWarnings("unchecked")
public class DelayMessageClient {

    private final SparrowSchedulerProperties props;
    private final RestTemplate rest;
    private final ObjectMapper mapper;
    private static final String HMAC_ALGO = "HmacSHA256";

    public DelayMessageClient(SparrowSchedulerProperties properties, ObjectMapper mapper) {
        this.props = Objects.requireNonNull(properties, "properties");
        this.mapper = mapper != null ? mapper : new ObjectMapper();
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        factory.setReadTimeout(properties.getReadTimeoutMs());
        this.rest = new RestTemplate(factory);
    }

    // ========================= 公开 API =========================

    /**
     * 提交延时消息（最短参数版）
     */
    public Long submit(String topic, long delay, java.util.concurrent.TimeUnit unit, Object body) {
        return submitDelayMessage(topic, delay, unit, body, null, null, null);
    }

    /**
     * 提交延时消息（全参数）
     *
     * @param topic       主题
     * @param delay       延时时长
     * @param unit        延时单位
     * @param body        消息体（任意可 JSON 序列化对象）
     * @param callbackUrl 可选回调 URL
     * @param namespaceId 可选命名空间 ID（null 走配置默认）
     * @param traceId     可选 Trace ID（null 自动生成）
     * @return 消息 ID（msgId）
     */
    @SuppressWarnings("unchecked")
    public Long submitDelayMessage(String topic,
                                   long delay,
                                   java.util.concurrent.TimeUnit unit,
                                   Object body,
                                   String callbackUrl,
                                   Long namespaceId,
                                   String traceId) {
        if (!StringUtils.hasText(topic)) throw new IllegalArgumentException("topic 不能为空");
        long delayMs = unit.toMillis(Math.max(0L, delay));
        long nsId = namespaceId != null ? namespaceId : props.getNamespaceId();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("topic", topic);
        payload.put("delayMs", delayMs);
        payload.put("namespaceId", nsId);
        try {
            payload.put("body", body == null ? "" : mapper.writeValueAsString(body));
        } catch (Exception e) {
            throw new IllegalStateException("body 序列化失败", e);
        }
        if (StringUtils.hasText(callbackUrl)) payload.put("callbackUrl", callbackUrl);

        String tid = StringUtils.hasText(traceId) ? traceId : UUID.randomUUID().toString().replace("-", "");
        HttpHeaders headers = buildAuthHeaders("POST", "/api/delay-message/submit", payload, tid);
        HttpEntity<Map<String, Object>> req = new HttpEntity<>(payload, headers);

        String url = baseUrl() + "/api/delay-message/submit";
        Map<String, Object> resp;
        try {
            resp = rest.postForObject(url, req, Map.class);
        } catch (Exception e) {
            throw new RuntimeException("Sparrow Scheduler 请求失败: " + e.getMessage(), e);
        }
        if (resp == null) throw new IllegalStateException("Sparrow Scheduler 返回空响应");
        Object code = resp.get("code");
        if (code != null && !Objects.equals(0, ((Number) code).intValue())
                && !Objects.equals("200", String.valueOf(code))
                && !Objects.equals("0", String.valueOf(code))) {
            throw new IllegalStateException("Sparrow Scheduler 返回错误: " + resp);
        }
        Object data = resp.get("data");
        if (data == null) throw new IllegalStateException("Sparrow Scheduler 响应无 data: " + resp);
        Object msgId = data instanceof Map ? ((Map<String, Object>) data).get("msgId") : data;
        if (msgId == null) throw new IllegalStateException("Sparrow Scheduler 响应无 msgId: " + resp);
        return msgId instanceof Number ? ((Number) msgId).longValue() : Long.parseLong(msgId.toString());
    }

    /**
     * 取消延时消息
     */
    public boolean cancelDelayMessage(Long msgId) {
        if (msgId == null) throw new IllegalArgumentException("msgId 不能为空");
        String path = "/api/delay-message/cancel/" + msgId;
        HttpHeaders headers = buildAuthHeaders("DELETE", path, null, UUID.randomUUID().toString().replace("-", ""));
        HttpEntity<Void> req = new HttpEntity<>(headers);
        try {
            Map<String, Object> resp = rest.postForObject(baseUrl() + path, req, Map.class);
            // DELETE 语义下，有的接口实现会用 GET / POST，这里用 postForObject 模拟；
            // 生产可基于实际后端 controller 改成 rest.exchange(DELETE)
            return resp != null && (Objects.equals(0, resp.get("code")) || Objects.equals("0", String.valueOf(resp.get("code"))));
        } catch (Exception e) {
            throw new RuntimeException("Sparrow Scheduler 取消失败: " + e.getMessage(), e);
        }
    }

    // ========================= 内部工具 =========================

    private String baseUrl() {
        String endpoint = props.getEndpoint();
        while (endpoint.endsWith("/")) endpoint = endpoint.substring(0, endpoint.length() - 1);
        return endpoint;
    }

    /**
     * 构造 HMAC 签名请求头
     * <pre>
     *   StringToSign = Timestamp + "\n" + Method + "\n" + Path + "\n" + Hex(SHA256(BodyBytes))
     *   Signature = HEX(HMAC-SHA256(SecretKey, StringToSign))
     * </pre>
     */
    private HttpHeaders buildAuthHeaders(String method, String path, Object bodyObj, String traceId) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        h.set("X-Trace-Id", traceId);
        if (!StringUtils.hasText(props.getAccessKey())) return h; // 未配置 AK/SK 时跳过签名

        long ts = System.currentTimeMillis() / 1000L;
        String bodyJson;
        try {
            bodyJson = bodyObj == null ? "" : mapper.writeValueAsString(bodyObj);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        String bodyDigest = sha256Hex(bodyJson.getBytes(StandardCharsets.UTF_8));
        String toSign = ts + "\n" + method.toUpperCase() + "\n" + path + "\n" + bodyDigest;
        String signature = hmacSha256Hex(props.getSecretKey(), toSign);

        h.set("X-Sparrow-Access-Key", props.getAccessKey());
        h.set("X-Sparrow-Timestamp", String.valueOf(ts));
        h.set("X-Sparrow-Signature", signature);
        h.set("X-Sparrow-Signature-Method", HMAC_ALGO);
        return h;
    }

    private static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest(data));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    private static String hmacSha256Hex(String key, String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), HMAC_ALGO));
            return toHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 不可用", e);
        }
    }

    private static String toHex(byte[] b) {
        StringBuilder sb = new StringBuilder(b.length * 2);
        for (byte x : b) sb.append(String.format("%02x", x));
        return sb.toString();
    }
}
