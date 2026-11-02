package com.sparrow.scheduler.admin.core.wheel;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 持久化任务DTO
 * <p>
 * 用于任务的JSON序列化和反序列化，包含任务ID、类型、到期时间、业务参数等信息。
 * 存储在Redis ZSet中，用于集群重启恢复。
 *
 * @author Sparrow Scheduler Team
 * @version 1.0.0
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersistentTaskDTO {

    /**
     * 任务ID
     */
    private Long taskId;

    /**
     * 任务类型（用于恢复时注册回调）
     * 示例：CRON_TASK, DELAY_MESSAGE, EXECUTOR_HEARTBEAT 等
     */
    private String taskType;

    /**
     * 到期时间戳（毫秒）
     */
    private Long deadline;

    /**
     * 业务参数（JSON格式，用于恢复时重建任务上下文）
     */
    private String bizParam;

    /**
     * 创建时间戳
     */
    private Long createTime;

    /**
     * 序列化版本号
     */
    @Builder.Default
    private Integer version = 1;

    /**
     * 转换为JSON字符串
     *
     * @return JSON字符串
     */
    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append('{');
        sb.append("\"taskId\":").append(taskId != null ? taskId : "null").append(',');
        sb.append("\"taskType\":").append(taskType != null ? "\"" + escapeJson(taskType) + "\"" : "null").append(',');
        sb.append("\"deadline\":").append(deadline != null ? deadline : "null").append(',');
        sb.append("\"bizParam\":").append(bizParam != null ? "\"" + escapeJson(bizParam) + "\"" : "null").append(',');
        sb.append("\"createTime\":").append(createTime != null ? createTime : "null").append(',');
        sb.append("\"version\":").append(version != null ? version : 1);
        sb.append('}');
        return sb.toString();
    }

    /**
     * 从JSON字符串解析
     *
     * @param json JSON字符串
     * @return DTO对象
     */
    public static PersistentTaskDTO fromJson(String json) {
        if (json == null || json.trim().isEmpty()) {
            return null;
        }
        try {
            Long taskId = getLongField(json, "taskId");
            String taskType = getStringField(json, "taskType");
            Long deadline = getLongField(json, "deadline");
            String bizParam = getStringField(json, "bizParam");
            Long createTime = getLongField(json, "createTime");
            Integer version = getIntField(json, "version");

            return PersistentTaskDTO.builder()
                    .taskId(taskId)
                    .taskType(taskType)
                    .deadline(deadline)
                    .bizParam(bizParam)
                    .createTime(createTime)
                    .version(version != null ? version : 1)
                    .build();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 简化的JSON解析（支持嵌套JSON）
     *
     * @param json  JSON字符串
     * @param field 字段名
     * @return 字段值
     */
    private static String getStringField(String json, String field) {
        String key = "\"" + field + "\":";
        int keyIndex = json.indexOf(key);
        if (keyIndex == -1) return null;

        int valueStart = keyIndex + key.length();
        // 跳过空格
        while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
            valueStart++;
        }

        if (valueStart >= json.length()) return null;

        // 处理null
        if (json.substring(valueStart).startsWith("null")) return null;

        // 处理字符串值（可能包含嵌套JSON）
        if (json.charAt(valueStart) == '"') {
            // 找到闭合引号，考虑转义和嵌套
            int end = valueStart + 1;
            boolean inNested = false;
            int nestedBraceCount = 0;
            while (end < json.length()) {
                char c = json.charAt(end);
                if (c == '\\') {
                    end += 2;
                    continue;
                }
                if (c == '"' && !inNested) {
                    // 检查后面是否跟着:（表示是一个key）
                    int nextNonSpace = end + 1;
                    while (nextNonSpace < json.length() && Character.isWhitespace(json.charAt(nextNonSpace))) {
                        nextNonSpace++;
                    }
                    // 检查是否是对象的结束
                    if (nextNonSpace >= json.length() || json.charAt(nextNonSpace) == ',' || json.charAt(nextNonSpace) == '}') {
                        break;
                    }
                }
                end++;
            }
            // 提取原始字符串并还原转义
            String rawValue = json.substring(valueStart + 1, end);
            return unescapeJson(rawValue);
        }

        return null;
    }

    private static Long getLongField(String json, String field) {
        String key = "\"" + field + "\":";
        int keyIndex = json.indexOf(key);
        if (keyIndex == -1) return null;

        int valueStart = keyIndex + key.length();
        while (valueStart < json.length() && Character.isWhitespace(json.charAt(valueStart))) {
            valueStart++;
        }

        if (valueStart >= json.length()) return null;
        if (json.substring(valueStart).startsWith("null")) return null;

        int end = valueStart;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }

        try {
            return Long.parseLong(json.substring(valueStart, end));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer getIntField(String json, String field) {
        Long val = getLongField(json, field);
        return val != null ? val.intValue() : null;
    }

    /**
     * JSON字符串转义
     */
    private static String escapeJson(String s) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * JSON字符串反转义
     */
    private static String unescapeJson(String s) {
        if (s == null) return null;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) == '\\' && i + 1 < s.length()) {
                char next = s.charAt(i + 1);
                switch (next) {
                    case '"': sb.append('"'); i++; break;
                    case '\\': sb.append('\\'); i++; break;
                    case 'n': sb.append('\n'); i++; break;
                    case 'r': sb.append('\r'); i++; break;
                    case 't': sb.append('\t'); i++; break;
                    default: sb.append(s.charAt(i));
                }
            } else {
                sb.append(s.charAt(i));
            }
        }
        return sb.toString();
    }

    /**
     * 计算剩余时间
     *
     * @return 剩余时间（毫秒）
     */
    public long getRemainingMs() {
        if (deadline == null) return 0;
        long remaining = deadline - System.currentTimeMillis();
        return Math.max(0, remaining);
    }

    /**
     * 判断是否到期
     *
     * @return 是否到期
     */
    public boolean isExpired() {
        if (deadline == null) return true;
        return System.currentTimeMillis() >= deadline;
    }

    /**
     * 创建默认实例
     *
     * @param taskId   任务ID
     * @param deadline 到期时间
     * @return DTO实例
     */
    public static PersistentTaskDTO of(Long taskId, Long deadline) {
        return PersistentTaskDTO.builder()
                .taskId(taskId)
                .deadline(deadline)
                .createTime(System.currentTimeMillis())
                .version(1)
                .build();
    }

    /**
     * 创建带类型的实例
     *
     * @param taskId   任务ID
     * @param taskType 任务类型
     * @param deadline 到期时间
     * @return DTO实例
     */
    public static PersistentTaskDTO of(Long taskId, String taskType, Long deadline) {
        return PersistentTaskDTO.builder()
                .taskId(taskId)
                .taskType(taskType)
                .deadline(deadline)
                .createTime(System.currentTimeMillis())
                .version(1)
                .build();
    }

    @Override
    public String toString() {
        return "PersistentTaskDTO{" +
                "taskId=" + taskId +
                ", taskType='" + taskType + '\'' +
                ", deadline=" + deadline +
                ", bizParam='" + bizParam + '\'' +
                ", createTime=" + createTime +
                ", version=" + version +
                '}';
    }
}
