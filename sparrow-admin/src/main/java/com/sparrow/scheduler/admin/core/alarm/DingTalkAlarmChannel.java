package com.sparrow.scheduler.admin.core.alarm;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.sparrow.scheduler.admin.entity.AlarmConfig;
import com.sparrow.scheduler.admin.enums.AlarmChannelEnum;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;
import java.util.Base64;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 钉钉机器人告警渠道
 */
@Slf4j
@Component
public class DingTalkAlarmChannel implements AlarmChannel {

    private static final String DINGTALK_MSG_TYPE_TEXT = "text";
    private static final String DINGTALK_MSG_TYPE_MARKDOWN = "markdown";

    @Override
    public String getChannelType() {
        return AlarmChannelEnum.DINGTALK.getCode();
    }

    @Override
    public boolean send(AlarmConfig config, AlarmMessage message) {
        try {
            String webhookUrl = config.getWebhookUrl();
            if (webhookUrl == null || webhookUrl.isEmpty()) {
                log.error("[钉钉告警] Webhook URL未配置");
                MetricsManager.recordAlarm("dingtalk", "config_error");
                return false;
            }

            // 构建钉钉请求体
            JSONObject body = new JSONObject();

            // 根据内容长度选择消息类型
            if (message.getContent() != null && message.getContent().length() > 200) {
                body.set("msgtype", DINGTALK_MSG_TYPE_MARKDOWN);
                body.set("markdown", buildMarkdown(message));
            } else {
                body.set("msgtype", DINGTALK_MSG_TYPE_TEXT);
                body.set("text", buildText(message));
            }

            // @成员配置
            JSONObject at = new JSONObject();
            if (message.getAtAll() != null && message.getAtAll()) {
                at.set("isAtAll", true);
            } else {
                List<String> atList = message.getAtMobiles();
                if (atList != null && !atList.isEmpty()) {
                    at.set("atMobiles", atList);
                }
            }
            body.set("at", at);

            // 如果配置了加签密钥，添加签名
            String url = webhookUrl;
            if (config.getSecret() != null && !config.getSecret().isEmpty()) {
                url = addSign(webhookUrl, config.getSecret());
            }

            // 发送请求
            HttpResponse response = HttpRequest.post(url)
                    .body(body.toString())
                    .contentType("application/json")
                    .timeout(5000)
                    .execute();

            JSONObject result = JSONUtil.parseObj(response.body());
            int errcode = result.getInt("errcode", -1);

            if (errcode == 0) {
                log.info("[钉钉告警] 发送成功: scenario={}, targetId={}", 
                        message.getScenario(), message.getTargetId());
                MetricsManager.recordAlarm("dingtalk", "success");
                return true;
            } else {
                log.error("[钉钉告警] 发送失败: errcode={}, errmsg={}", 
                        errcode, result.getStr("errmsg"));
                MetricsManager.recordAlarm("dingtalk", "send_failed");
                return false;
            }

        } catch (Exception e) {
            log.error("[钉钉告警] 发送异常: scenario={}, targetId={}", 
                    message.getScenario(), message.getTargetId(), e);
            MetricsManager.recordAlarm("dingtalk", "exception");
            return false;
        }
    }

    /**
     * 构建text类型消息
     */
    private JSONObject buildText(AlarmMessage message) {
        JSONObject text = new JSONObject();
        StringBuilder content = new StringBuilder();
        content.append("【Sparrow Scheduler 告警通知】\n\n");
        content.append("告警类型：").append(getScenarioDesc(message.getScenario())).append("\n");
        content.append("告警级别：").append(message.getLevel()).append("\n");
        content.append("目标：").append(message.getTargetName()).append("\n");
        content.append("时间：").append(java.time.LocalDateTime.now().toString().replace("T", " ")).append("\n");
        if (message.getErrorMsg() != null) {
            content.append("异常信息：").append(message.getErrorMsg()).append("\n");
        }
        if (message.getDetailUrl() != null) {
            content.append("详情链接：").append(message.getDetailUrl());
        }
        text.set("content", content.toString());
        return text;
    }

    /**
     * 构建markdown类型消息
     */
    private JSONObject buildMarkdown(AlarmMessage message) {
        JSONObject markdown = new JSONObject();
        StringBuilder content = new StringBuilder();
        content.append("### 🔔 Sparrow Scheduler 告警通知\n\n");
        content.append("> **告警类型**: ").append(getScenarioDesc(message.getScenario())).append("\n\n");
        content.append("> **告警级别**: ").append(getLevelIcon(message.getLevel())).append(" ").append(message.getLevel()).append("\n\n");
        content.append("> **目标**: ").append(message.getTargetName()).append("\n\n");
        content.append("> **时间**: ").append(java.time.LocalDateTime.now().toString().replace("T", " ")).append("\n\n");
        if (message.getErrorMsg() != null) {
            content.append("> **异常信息**: \n\n```\n").append(message.getErrorMsg()).append("\n```\n\n");
        }
        if (message.getDetailUrl() != null) {
            content.append("> [查看详情](").append(message.getDetailUrl()).append(")\n");
        }
        markdown.set("title", message.getTitle());
        markdown.set("text", content.toString());
        return markdown;
    }

    /**
     * 钉钉加签
     */
    private String addSign(String webhookUrl, String secret) {
        try {
            long timestamp = System.currentTimeMillis();
            String stringToSign = timestamp + "\n" + secret;
            
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] signData = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
            String sign = URLEncoder.encode(Base64.getEncoder().encodeToString(signData), "UTF-8");
            
            String separator = webhookUrl.contains("?") ? "&" : "?";
            return webhookUrl + separator + "timestamp=" + timestamp + "&sign=" + sign;
        } catch (Exception e) {
            log.error("[钉钉告警] 加签失败", e);
            return webhookUrl;
        }
    }

    private String getScenarioDesc(String scenario) {
        if (scenario == null) return "";
        switch (scenario) {
            case "TASK_FAILURE": return "任务失败";
            case "TASK_TIMEOUT": return "任务超时";
            case "EXECUTOR_OFFLINE": return "执行器离线";
            case "MAX_RETRY_EXHAUSTED": return "重试耗尽";
            case "DEAD_MESSAGE": return "消息死信";
            case "EXECUTOR_UNAVAILABLE": return "执行器不可用";
            default: return scenario;
        }
    }

    private String getLevelIcon(String level) {
        if (level == null) return "";
        switch (level) {
            case "INFO": return "ℹ️";
            case "WARN": return "⚠️";
            case "ERROR": return "❌";
            default: return "";
        }
    }
}
