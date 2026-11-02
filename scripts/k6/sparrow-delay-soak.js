// ====================================================================
// Sparrow Scheduler 延时消息浸泡压测脚本 (K6)
// --------------------------------------------------------------------
// 目标：向 /api/delay-message/submit 持续注入 100 万条消息，
//       每条消息延时 10~60 秒随机；总时长 72 小时。
//       消息体 JSON 包含提交时间戳（submit_epoch_ms），便于在消费端
//       或 DB 侧用 expect_trigger_time / 实际触发时间计算触发误差。
//
// 运行：
//   # 基础运行（4 VU × 72h，吞吐 ~3.86 req/s，累计约 100 万次 submit）
//   k6 run -e SPARROW_ENDPOINT=http://localhost:8080 \
//          -e NAMESPACE_ID=1 \
//          scripts/k6/sparrow-delay-soak.js
//
//   # 提速到 20 VU（吞吐≈19 req/s，72h ≈ 500 万条）
//   k6 run -e VUS=20 scripts/k6/sparrow-delay-soak.js
//
//   # 到达率模式：3.858 req/s，72h（精确到 100 万条）
//   k6 run -e ARRIVAL_RATE=4 -e DURATION_HOURS=72 scripts/k6/sparrow-delay-soak.js
// ====================================================================

import http from 'k6/http';
import { check, sleep } from 'k6';
import { randomIntBetween, randomString, uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

// ---------------- 环境变量（可在命令行用 -e K=V 覆盖） ----------------
const ENDPOINT     = __ENV.SPARROW_ENDPOINT  || 'http://localhost:8080';
const ACCESS_KEY   = __ENV.SPARROW_ACCESS_KEY || '';
const SECRET_KEY   = __ENV.SPARROW_SECRET_KEY || '';   // 仅用于签名
const NAMESPACE_ID = (__ENV.NAMESPACE_ID ? parseInt(__ENV.NAMESPACE_ID, 10) : 1);
const TOPIC_PREFIX = __ENV.TOPIC_PREFIX || 'soak_delay';
const VUS          = parseInt(__ENV.VUS || '4', 10);
const ITER_PER_VU  = parseInt(__ENV.ITER_PER_VU || '', 10); // 留空走时长模式
const DURATION_HOURS = parseFloat(__ENV.DURATION_HOURS || '72'); // 默认 72h
const USE_ARRIVAL  = (__ENV.ARRIVAL_RATE && __ENV.ARRIVAL_RATE !== '');

// ===== K6 Options =====
// 1) 到达率模式：精确控制 QPS（更贴近真实系统预期，推荐）
// 2) VU 模式：总次数 = VUS * ITER_PER_VU
const optionsBase = {
    userAgent: 'sparrow-scheduler/k6-soak/1.0',
    thresholds: {
        // 请求成功率必须 100%（或 >= 99.999% 给网络抖动留容差）
        http_req_failed: ['rate<0.0001'],
        // submit 接口响应：P95 < 200ms，P99 < 500ms（纯写入 DB + Redis 不应很慢）
        http_req_duration: ['p(95)<200', 'p(99)<500'],
        checks: ['rate>0.9999'],
    },
    summaryTrendStats: ['avg', 'min', 'med', 'max', 'p(90)', 'p(95)', 'p(99)', 'count'],
    teardownTimeout: '2m',
};

export let options;
if (USE_ARRIVAL) {
    const ARRIVAL_RATE = parseInt(__ENV.ARRIVAL_RATE, 10);
    options = Object.assign({}, optionsBase, {
        scenarios: {
            soak_arrivals: {
                executor: 'constant-arrival-rate',
                rate: ARRIVAL_RATE,
                timeUnit: '1s',
                duration: `${DURATION_HOURS}h`,
                preAllocatedVUs: Math.max(20, ARRIVAL_RATE * 4),
                maxVUs: 500,
            },
        },
    });
} else if (ITER_PER_VU > 0) {
    options = Object.assign({}, optionsBase, {
        vus: VUS,
        iterations: VUS * ITER_PER_VU,
        maxDuration: `${DURATION_HOURS}h`,
    });
} else {
    // 默认：N 个 VU 无限循环 72h（每个 VU 发 ~25 万条 => 总体 ~100 万条）
    options = Object.assign({}, optionsBase, {
        vus: VUS,
        duration: `${DURATION_HOURS}h`,
    });
}

// ---------------- Helpers ----------------

function baseURL() { return ENDPOINT.replace(/\/+$/, ''); }

/**
 * 极简 HMAC-SHA256：k6 内置 crypto 支持。
 * 签名格式（同 Java/Python SDK）:
 *   StringToSign = timestamp \n method \n path \n sha256Hex(body)
 *   Signature    = HEX(HMAC-SHA256(secret, StringToSign))
 */
function signedHeaders(method, path, payloadJSON, traceId) {
    const hdr = {
        'Content-Type': 'application/json',
        Accept: 'application/json',
        'X-Trace-Id': traceId,
    };
    if (!ACCESS_KEY) return hdr;

    // @ts-ignore - k6 crypto 模块
    const crypto = require('k6/crypto');
    const ts = Math.floor(Date.now() / 1000);
    const bodyDigest = crypto.sha256(payloadJSON || '', 'hex');
    const toSign = `${ts}\n${method.toUpperCase()}\n${path}\n${bodyDigest}`;
    const signature = crypto.hmac('sha256', SECRET_KEY, toSign, 'hex');

    hdr['X-Sparrow-Access-Key']      = ACCESS_KEY;
    hdr['X-Sparrow-Timestamp']       = String(ts);
    hdr['X-Sparrow-Signature']       = signature;
    hdr['X-Sparrow-Signature-Method'] = 'HmacSHA256';
    return hdr;
}

// ---------------- Main VU Iteration ----------------

export default function delaySoakIteration() {
    // 每条消息随机 Topic 分区（10个子主题），验证分 topic 统计、路由等能力
    const topic = `${TOPIC_PREFIX}_${randomIntBetween(0, 9)}`;
    // 延时 10~60 秒随机（秒级粒度，足以覆盖秒轮/分轮降级各代码路径）
    const delayMs = randomIntBetween(10, 60) * 1000;
    const traceId = uuidv4().replace(/-/g, '');

    const submitEpochMs = Date.now();
    const body = JSON.stringify({
        u: randomString(8),
        order_id: `SOAK-${traceId}`,
        submit_epoch_ms: submitEpochMs,
        delay_ms: delayMs,
        meta: {
            k6_vu: __VU,
            k6_iter: __ITER,
        },
    });

    const payload = {
        topic,
        delayMs,
        namespaceId: NAMESPACE_ID,
        body,
        // 回调 URL：浸泡测试默认不发回调；如果要端到端验证回调，可指向一个 200 直接返回的 sink 服务（例如 mockbin）
        // callbackUrl: 'http://mockbin:8080/request/bin/sparrow-soak-callback',
    };
    const payloadJSON = JSON.stringify(payload);
    const path = '/api/delay-message/submit';
    const headers = signedHeaders('POST', path, payloadJSON, traceId);

    const resp = http.post(`${baseURL()}${path}`, payloadJSON, { headers, tags: { op: 'submit' } });
    check(resp, {
        'submit status is 200': (r) => r.status === 200,
        'submit code = 0/200': (r) => {
            try {
                const j = r.json();
                const c = String(j.code ?? j.statusCode ?? r.status);
                return c === '0' || c === '200';
            } catch (_) { return false; }
        },
        'submit body has msgId': (r) => {
            try {
                const j = r.json();
                const data = j.data || {};
                return !!data.msgId;
            } catch (_) { return false; }
        },
    });

    // 节奏控制：到达率模式不需要 sleep；VU 循环模式下加 ~250ms 节拍
    //   4 VU × 4 req/s ~= 16 req/s × 72h ≈ 414 万条（已足够；或把 sleep(1.0) 降频到 ~4 req/s）
    if (!USE_ARRIVAL) {
        // 默认每个 VU 每 ~1 秒一次（4 VU → ~4 req/s → ~103 万条 / 72h）
        sleep(1.0);
    }
}

// ---------------- Teardown：总结（可选） ----------------
export function teardown(data) {
    // 此处可添加 end-of-test 探针，比如写入某个告警通道
    console.log('[soak] teardown');
}
