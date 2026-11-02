package com.sparrow.scheduler.sdk.registry;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.util.HashMap;
import java.util.Map;

/**
 * 执行器注册器
 * 负责向调度中心注册、心跳和注销
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutorRegistry {

    private final SchedulerExecutorProperties properties;

    // 注册状态
    private volatile boolean registered = false;

    // 节点ID
    private Long nodeId;

    /**
     * 获取节点地址（IP:Port）
     */
    public String getNodeAddress() {
        try {
            String ip = InetAddress.getLocalHost().getHostAddress();
            return ip + ":" + properties.getPort();
        } catch (Exception e) {
            log.error("获取本机IP失败", e);
            return "127.0.0.1:" + properties.getPort();
        }
    }

    /**
     * 向调度中心注册
     *
     * @return 是否注册成功
     */
    public boolean register() {
        if (!properties.getEnabled()) {
            log.info("[执行器注册] 注册功能已禁用");
            return false;
        }

        try {
            String url = properties.getAdminAddress() + "/registry/register";
            String address = getNodeAddress();

            Map<String, Object> body = new HashMap<>();
            body.put("appName", properties.getAppName());
            body.put("address", address);
            body.put("weight", properties.getWeight());
            body.put("appDesc", properties.getAppDesc());

            log.info("[执行器注册] 开始注册: appName={}, address={}, weight={}", 
                    properties.getAppName(), address, properties.getWeight());

            HttpResponse response = HttpRequest.post(url)
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            if (response.isOk()) {
                JSONObject result = JSONUtil.parseObj(response.body());
                if (result.getInt("code") == 200) {
                    nodeId = result.getLong("data");
                    registered = true;
                    log.info("[执行器注册] 注册成功: appName={}, address={}, nodeId={}", 
                            properties.getAppName(), address, nodeId);
                    return true;
                } else {
                    log.error("[执行器注册] 注册失败: {}", result.getStr("message"));
                }
            } else {
                log.error("[执行器注册] 请求失败: status={}", response.getStatus());
            }
        } catch (Exception e) {
            log.error("[执行器注册] 注册异常: appName={}", properties.getAppName(), e);
        }

        return false;
    }

    /**
     * 发送心跳
     *
     * @return 是否成功
     */
    public boolean heartbeat() {
        if (!registered) {
            // 未注册，先尝试注册
            return register();
        }

        try {
            String url = properties.getAdminAddress() + "/registry/heartbeat";
            String address = getNodeAddress();

            Map<String, Object> body = new HashMap<>();
            body.put("appName", properties.getAppName());
            body.put("address", address);

            HttpResponse response = HttpRequest.post(url)
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            if (response.isOk()) {
                JSONObject result = JSONUtil.parseObj(response.body());
                if (result.getInt("code") == 200) {
                    log.debug("[心跳上报] 成功: appName={}, address={}", 
                            properties.getAppName(), address);
                    return true;
                } else {
                    log.warn("[心跳上报] 失败: {}", result.getStr("message"));
                    // 心跳失败可能是因为节点已被删除，尝试重新注册
                    registered = false;
                    return register();
                }
            } else {
                log.error("[心跳上报] 请求失败: status={}", response.getStatus());
            }
        } catch (Exception e) {
            log.error("[心跳上报] 异常: appName={}", properties.getAppName(), e);
        }

        return false;
    }

    /**
     * 注销执行器
     */
    public void unregister() {
        if (!registered) {
            return;
        }

        try {
            String url = properties.getAdminAddress() + "/registry/unregister";
            String address = getNodeAddress();

            Map<String, Object> body = new HashMap<>();
            body.put("appName", properties.getAppName());
            body.put("address", address);

            log.info("[执行器注销] 开始注销: appName={}, address={}", 
                    properties.getAppName(), address);

            HttpResponse response = HttpRequest.post(url)
                    .body(JSONUtil.toJsonStr(body))
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            if (response.isOk()) {
                JSONObject result = JSONUtil.parseObj(response.body());
                if (result.getInt("code") == 200) {
                    registered = false;
                    log.info("[执行器注销] 注销成功: appName={}, address={}", 
                            properties.getAppName(), address);
                } else {
                    log.warn("[执行器注销] 注销失败: {}", result.getStr("message"));
                }
            } else {
                log.error("[执行器注销] 请求失败: status={}", response.getStatus());
            }
        } catch (Exception e) {
            log.error("[执行器注销] 注销异常: appName={}", properties.getAppName(), e);
        }
    }

    /**
     * 是否已注册
     */
    public boolean isRegistered() {
        return registered;
    }

    /**
     * 获取节点ID
     */
    public Long getNodeId() {
        return nodeId;
    }
}