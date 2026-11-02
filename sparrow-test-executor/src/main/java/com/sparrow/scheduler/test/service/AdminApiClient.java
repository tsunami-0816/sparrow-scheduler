package com.sparrow.scheduler.test.service;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONArray;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * 调度中心 API 客户端
 * <p>
 * 封装与调度中心的交互：登录、投递延时消息、创建定时任务等。
 */
@Slf4j
@Component
public class AdminApiClient {

    @Value("${test.scenario.admin-url:http://localhost:8080}")
    private String adminUrl;

    @Value("${test.scenario.admin-username:admin}")
    private String username;

    @Value("${test.scenario.admin-password:123456}")
    private String password;

    private String cachedToken;

    /**
     * 登录获取 JWT Token
     */
    public String login() {
        Map<String, String> body = new HashMap<>();
        body.put("username", username);
        body.put("password", password);

        try {
            HttpResponse response = HttpRequest.post(adminUrl + "/api/auth/login")
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            JSONObject json = JSONUtil.parseObj(response.body());
            if (json.getInt("code") == 200) {
                JSONObject data = json.getJSONObject("data");
                cachedToken = data.getStr("token");
                log.info("[AdminApiClient] 登录成功");
                return cachedToken;
            } else {
                log.error("[AdminApiClient] 登录失败: {}", json.getStr("msg"));
                throw new RuntimeException("登录失败: " + json.getStr("msg"));
            }
        } catch (Exception e) {
            log.error("[AdminApiClient] 登录异常: {}", e.getMessage());
            throw new RuntimeException("登录异常: " + e.getMessage(), e);
        }
    }

    /**
     * 获取Token（带缓存）
     */
    public String getToken() {
        if (cachedToken == null || cachedToken.isEmpty()) {
            login();
        }
        return cachedToken;
    }

    /**
     * 投递延时消息
     *
     * @return 消息ID
     */
    public Long submitDelayMessage(String topic, String bizId, String body,
                                   long delayMs, String callbackUrl, Integer maxRetry) {
        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("topic", topic);
        requestBody.put("bizId", bizId);
        requestBody.put("body", body);
        requestBody.put("delayMs", delayMs);
        requestBody.put("callbackUrl", callbackUrl);
        if (maxRetry != null) {
            requestBody.put("maxRetry", maxRetry);
        }

        try {
            HttpResponse response = HttpRequest.post(adminUrl + "/api/delay-messages")
                    .header("Authorization", "Bearer " + getToken())
                    .body(JSONUtil.toJsonStr(requestBody))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            JSONObject json = JSONUtil.parseObj(response.body());
            if (json.getInt("code") == 200) {
                Long msgId = json.getLong("data");
                log.info("[AdminApiClient] 延时消息投递成功: msgId={}, topic={}, bizId={}, delayMs={}",
                        msgId, topic, bizId, delayMs);
                return msgId;
            } else {
                throw new RuntimeException("投递延时消息失败: " + json.getStr("msg"));
            }
        } catch (Exception e) {
            log.error("[AdminApiClient] 投递延时消息异常: {}", e.getMessage());
            throw new RuntimeException(e.getMessage(), e);
        }
    }

    /**
     * 创建定时任务
     *
     * @return 任务ID
     */
    public Long createTask(Map<String, Object> taskConfig) {
        try {
            HttpResponse response = HttpRequest.post(adminUrl + "/api/tasks")
                    .header("Authorization", "Bearer " + getToken())
                    .body(JSONUtil.toJsonStr(taskConfig))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            JSONObject json = JSONUtil.parseObj(response.body());
            if (json.getInt("code") == 200) {
                Long taskId = json.getLong("data");
                log.info("[AdminApiClient] 创建任务成功: taskId={}", taskId);
                return taskId;
            } else {
                throw new RuntimeException("创建任务失败: " + json.getStr("msg"));
            }
        } catch (Exception e) {
            log.error("[AdminApiClient] 创建任务异常: {}", e.getMessage());
            throw new RuntimeException(e.getMessage(), e);
        }
    }

    /**
     * 创建执行器应用
     */
    public Long createExecutorApp(String appName, String appDesc, String routeStrategy) {
        Map<String, Object> body = new HashMap<>();
        body.put("appName", appName);
        body.put("appDesc", appDesc);
        body.put("routeStrategy", routeStrategy);
        body.put("status", 1);

        try {
            HttpResponse response = HttpRequest.post(adminUrl + "/api/executors/apps")
                    .header("Authorization", "Bearer " + getToken())
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            JSONObject json = JSONUtil.parseObj(response.body());
            if (json.getInt("code") == 200) {
                Long appId = json.getLong("data");
                log.info("[AdminApiClient] 创建执行器应用成功: appId={}", appId);
                return appId;
            } else {
                log.warn("[AdminApiClient] 创建执行器应用失败: {}", json.getStr("msg"));
                return null;
            }
        } catch (Exception e) {
            log.error("[AdminApiClient] 创建执行器应用异常: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 查询执行器应用列表
     */
    public JSONArray getExecutorApps() {
        try {
            HttpResponse response = HttpRequest.get(adminUrl + "/api/executors/apps/list")
                    .header("Authorization", "Bearer " + getToken())
                    .timeout(5000)
                    .execute();

            JSONObject json = JSONUtil.parseObj(response.body());
            if (json.getInt("code") == 200) {
                return json.getJSONArray("data");
            }
        } catch (Exception e) {
            log.error("[AdminApiClient] 查询执行器应用异常: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 根据应用名称获取 appId
     */
    public Long getAppIdByName(String appName) {
        JSONArray apps = getExecutorApps();
        if (apps == null) return null;
        for (int i = 0; i < apps.size(); i++) {
            JSONObject app = apps.getJSONObject(i);
            if (appName.equals(app.getStr("appName"))) {
                return app.getLong("appId");
            }
        }
        return null;
    }

    public String getAdminUrl() {
        return adminUrl;
    }
}
