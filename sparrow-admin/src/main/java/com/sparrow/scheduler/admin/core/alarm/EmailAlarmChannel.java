package com.sparrow.scheduler.admin.core.alarm;

import com.sparrow.scheduler.admin.entity.AlarmConfig;
import com.sparrow.scheduler.admin.enums.AlarmChannelEnum;
import com.sparrow.scheduler.common.monitor.MetricsManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import jakarta.mail.internet.MimeMessage;

/**
 * 邮件告警渠道
 * <p>
 * 仅在配置了 SMTP（spring.mail.host）时注册；未配置邮件时自动跳过，
 * 避免 JavaMailSender bean 缺失导致应用启动失败。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnBean(JavaMailSender.class)
public class EmailAlarmChannel implements AlarmChannel {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username:}")
    private String mailFrom;

    @Override
    public String getChannelType() {
        return AlarmChannelEnum.EMAIL.getCode();
    }

    @Override
    public boolean send(AlarmConfig config, AlarmMessage message) {
        try {
            String emailTo = config.getEmailTo();
            if (emailTo == null || emailTo.isEmpty()) {
                log.error("[邮件告警] 收件人未配置");
                MetricsManager.recordAlarm("email", "config_error");
                return false;
            }

            // 创建HTML邮件
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, "UTF-8");

            // 设置发件人（必须与认证用户名一致，否则SMTP返回 553/501）
            if (mailFrom != null && !mailFrom.isEmpty()) {
                helper.setFrom(mailFrom);
            }

            // 设置收件人
            helper.setTo(emailTo.split("[,;]"));

            // 设置抄送
            if (config.getEmailCc() != null && !config.getEmailCc().isEmpty()) {
                helper.setCc(config.getEmailCc().split("[,;]"));
            }

            // 设置主题
            String subject = buildSubject(config, message);
            helper.setSubject(subject);

            // 设置HTML内容
            String htmlContent = buildHtmlContent(message);
            helper.setText(htmlContent, true);

            // 发送
            mailSender.send(mimeMessage);

            log.info("[邮件告警] 发送成功: to={}, scenario={}, targetId={}",
                    emailTo, message.getScenario(), message.getTargetId());
            MetricsManager.recordAlarm("email", "success");
            return true;

        } catch (Exception e) {
            log.error("[邮件告警] 发送失败: scenario={}, targetId={}",
                    message.getScenario(), message.getTargetId(), e);
            MetricsManager.recordAlarm("email", "send_failed");
            return false;
        }
    }

    /**
     * 构建邮件主题
     */
    private String buildSubject(AlarmConfig config, AlarmMessage message) {
        StringBuilder subject = new StringBuilder();

        // 主题前缀
        if (config.getEmailSubject() != null && !config.getEmailSubject().isEmpty()) {
            subject.append(config.getEmailSubject()).append(" ");
        } else {
            subject.append("[Sparrow Scheduler] ");
        }

        // 级别图标
        if (message.getLevel() != null) {
            switch (message.getLevel()) {
                case "ERROR": subject.append("[严重] "); break;
                case "WARN": subject.append("[警告] "); break;
                case "INFO": subject.append("[信息] "); break;
            }
        }

        // 场景
        subject.append(getScenarioDesc(message.getScenario()));

        // 目标名称
        if (message.getTargetName() != null) {
            subject.append(" - ").append(message.getTargetName());
        }

        return subject.toString();
    }

    /**
     * 构建HTML内容
     */
    private String buildHtmlContent(AlarmMessage message) {
        return "<html>\n" +
               "<head>\n" +
               "  <style>\n" +
               "    body { font-family: Arial, sans-serif; margin: 20px; }\n" +
               "    .header { padding: 15px; border-radius: 5px; margin-bottom: 20px; }\n" +
               "    .header.error { background-color: #f8d7da; color: #721c24; }\n" +
               "    .header.warn { background-color: #fff3cd; color: #856404; }\n" +
               "    .header.info { background-color: #d1ecf1; color: #0c5460; }\n" +
               "    .content { margin: 10px 0; padding: 15px; background-color: #f8f9fa; border-radius: 5px; }\n" +
               "    .content pre { white-space: pre-wrap; word-wrap: break-word; }\n" +
               "    .info-row { margin: 8px 0; }\n" +
               "    .info-label { font-weight: bold; color: #495057; }\n" +
               "    .detail-link { color: #007bff; text-decoration: none; }\n" +
               "  </style>\n" +
               "</head>\n" +
               "<body>\n" +
               "  <div class=\"header " + getLevelCssClass(message.getLevel()) + "\">\n" +
               "    <h2 style=\"margin:0;\">🔔 " + message.getTitle() + "</h2>\n" +
               "  </div>\n" +
               "  <div class=\"info-row\">\n" +
               "    <span class=\"info-label\">告警类型：</span>" + getScenarioDesc(message.getScenario()) + "\n" +
               "  </div>\n" +
               "  <div class=\"info-row\">\n" +
               "    <span class=\"info-label\">告警级别：</span>" + message.getLevel() + "\n" +
               "  </div>\n" +
               "  <div class=\"info-row\">\n" +
               "    <span class=\"info-label\">目标：</span>" + message.getTargetName() + "\n" +
               "  </div>\n" +
               "  <div class=\"info-row\">\n" +
               "    <span class=\"info-label\">时间：</span>" + java.time.LocalDateTime.now().toString().replace("T", " ") + "\n" +
               "  </div>\n" +
               (message.getErrorMsg() != null ?
               "  <div class=\"info-row\">\n" +
               "    <span class=\"info-label\">异常信息：</span>\n" +
               "    <div class=\"content\"><pre>" + message.getErrorMsg() + "</pre></div>\n" +
               "  </div>\n" : "") +
               (message.getDetailUrl() != null ?
               "  <div class=\"info-row\">\n" +
               "    <a class=\"detail-link\" href=\"" + message.getDetailUrl() + "\">📋 查看详情</a>\n" +
               "  </div>\n" : "") +
               "  <hr style=\"margin: 20px 0; border: none; border-top: 1px solid #dee2e6;\">\n" +
               "  <p style=\"color: #6c757d; font-size: 12px;\">此邮件由 Sparrow Scheduler 自动发送，请勿直接回复。</p>\n" +
               "</body>\n" +
               "</html>";
    }

    private String getLevelCssClass(String level) {
        if (level == null) return "info";
        switch (level) {
            case "ERROR": return "error";
            case "WARN": return "warn";
            default: return "info";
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
}
