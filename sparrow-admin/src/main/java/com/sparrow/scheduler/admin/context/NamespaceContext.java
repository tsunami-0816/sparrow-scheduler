package com.sparrow.scheduler.admin.context;

/**
 * 命名空间上下文（基于 ThreadLocal 传递当前登录用户所属 namespaceId）
 * <p>
 * 一般在 JwtInterceptor 里设置，Service 层查询时读取，作为多租户过滤条件。
 */
public final class NamespaceContext {

    /**
     * 默认命名空间 ID = 1 （default）
     */
    public static final long DEFAULT_NAMESPACE_ID = 1L;

    private static final ThreadLocal<Long> NAMESPACE_ID = new ThreadLocal<>();

    private NamespaceContext() {}

    public static void set(Long namespaceId) {
        NAMESPACE_ID.set(namespaceId);
    }

    /**
     * 取当前 namespaceId，取不到返回 default
     */
    public static Long get() {
        Long v = NAMESPACE_ID.get();
        return v != null ? v : DEFAULT_NAMESPACE_ID;
    }

    /**
     * 非空才 set（避免 null 覆盖默认值）
     */
    public static void setIfAbsent(Long namespaceId) {
        if (namespaceId != null) {
            NAMESPACE_ID.set(namespaceId);
        }
    }

    public static void clear() {
        NAMESPACE_ID.remove();
    }
}
