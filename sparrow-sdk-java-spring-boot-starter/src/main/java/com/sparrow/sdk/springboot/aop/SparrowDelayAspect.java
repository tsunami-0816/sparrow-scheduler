package com.sparrow.sdk.springboot.aop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sparrow.sdk.springboot.annotation.SparrowDelay;
import com.sparrow.sdk.springboot.client.DelayMessageClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.beans.BeansException;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.expression.BeanFactoryResolver;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.expression.spel.support.StandardEvaluationContext;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * {@link SparrowDelay} 注解 AOP。
 * 行为：
 * <ol>
 *   <li>先放行被注解方法，拿到返回值 {@code #result}</li>
 *   <li>如果方法抛异常：不提交延时消息（认为业务未成功）</li>
 *   <li>方法成功返回后：根据 {@link SparrowDelay#bodySpEL()} 或 return value 序列化 body，
 *       通过 {@link DelayMessageClient} 提交延时消息。</li>
 *   <li>若 {@link SparrowDelay#failFast()} 为 false（默认），提交失败只打 warn 日志，不影响业务返回。</li>
 * </ol>
 */
@Slf4j
@Aspect
@RequiredArgsConstructor
public class SparrowDelayAspect implements ApplicationContextAware {

    private final DelayMessageClient client;
    private final ObjectMapper mapper;
    private final SpelExpressionParser parser = new SpelExpressionParser();
    private ApplicationContext appCtx;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        this.appCtx = applicationContext;
    }

    @Around("@annotation(anno)")
    public Object aroundSparrowDelay(ProceedingJoinPoint pjp, SparrowDelay anno) throws Throwable {
        // 1. 先执行业务方法（方法异常则直接抛出，不提交延时消息）
        Object result = pjp.proceed();

        try {
            // 2. 解析 body
            String body;
            if (StringUtils.hasText(anno.bodySpEL())) {
                Object bodyObj = evaluateSpEL(pjp, anno.bodySpEL(), result);
                body = bodyObj == null ? "" : (bodyObj instanceof String ? (String) bodyObj : mapper.writeValueAsString(bodyObj));
            } else {
                body = result == null ? "" : mapper.writeValueAsString(result);
            }

            String traceId = UUID.randomUUID().toString().replace("-", "");
            Long namespaceId = anno.namespaceId() == 0L ? null : anno.namespaceId();
            String callbackUrl = StringUtils.hasText(anno.callbackUrl()) ? anno.callbackUrl() : null;

            Long msgId = client.submitDelayMessage(
                    anno.topic(),
                    anno.delay(),
                    anno.timeUnit(),
                    body,
                    callbackUrl,
                    namespaceId,
                    traceId);

            log.debug("[SparrowDelay] 提交延时消息成功: topic={}, msgId={}, traceId={}, delay={}{}",
                    anno.topic(), msgId, traceId, anno.delay(), anno.timeUnit());
        } catch (Throwable t) {
            log.warn("[SparrowDelay] 提交延时消息失败: topic={}, method={}, error={}",
                    anno.topic(), pjp.getSignature().toShortString(), t.getMessage());
            if (anno.failFast()) {
                if (t instanceof RuntimeException) throw (RuntimeException) t;
                throw new IllegalStateException("提交延时消息失败(failFast=true)", t);
            }
        }
        return result;
    }

    private Object evaluateSpEL(ProceedingJoinPoint pjp, String spel, Object returnValue) {
        try {
            Method method = ((MethodSignature) pjp.getSignature()).getMethod();
            String[] argNames = ((MethodSignature) pjp.getSignature()).getParameterNames();
            Object[] args = pjp.getArgs();

            EvaluationContext ctx = new StandardEvaluationContext();
            if (appCtx != null) ((StandardEvaluationContext) ctx).setBeanResolver(new BeanFactoryResolver(appCtx));
            for (int i = 0; i < args.length; i++) {
                ctx.setVariable(argNames != null && argNames.length > i ? argNames[i] : "a" + i, args[i]);
            }
            ctx.setVariable("method", method);
            ctx.setVariable("result", returnValue);
            return parser.parseExpression(spel).getValue(ctx);
        } catch (Exception e) {
            log.warn("[SparrowDelay] SpEL解析失败: spel={}, error={}", spel, e.getMessage());
            return null;
        }
    }
}
