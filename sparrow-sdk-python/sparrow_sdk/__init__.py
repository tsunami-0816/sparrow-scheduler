"""
Sparrow Scheduler Python SDK
============================

提供最基础的两个函数封装：

- :func:`submit_delay_message`   提交延时消息（自动注入 trace_id、HMAC-SHA256 签名）
- :func:`cancel_delay_message`   取消延时消息

使用示例
--------

.. code-block:: python

    from sparrow_sdk import SparrowClient, submit_delay_message, cancel_delay_message
    import time

    client = SparrowClient(
        endpoint="http://localhost:8080",
        access_key="demo",
        secret_key="change-me",
        namespace_id=1,
    )

    # 提交一个 5 分钟后触发的 topic = "order_timeout" 消息
    msg_id = submit_delay_message(
        client,
        topic="order_timeout",
        delay_seconds=5 * 60,
        body={"order_id": "A123456789", "user_id": 1001},
        callback_url="https://biz.example.com/internal/sparrow/callback",
    )
    print("msg_id =", msg_id)

    # 取消
    # cancel_delay_message(client, msg_id)
"""

from __future__ import annotations

import hashlib
import hmac
import json
import time
import uuid
from dataclasses import dataclass, field
from typing import Any, Optional

import requests


@dataclass
class SparrowClient:
    """Sparrow Scheduler HTTP Client 配置"""

    endpoint: str
    access_key: str = ""
    secret_key: str = ""
    namespace_id: int = 0
    timeout: tuple[int, int] = (3, 8)  # (connect_timeout, read_timeout) seconds

    # 内部状态
    _session: requests.Session = field(default_factory=requests.Session, repr=False)

    def base_url(self) -> str:
        url = self.endpoint.rstrip("/")
        return url


# -------------------- 签名（与 Java 版 DelayMessageClient 一致） --------------------

def _sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _hmac_sha256_hex(secret: str, message: str) -> str:
    mac = hmac.new(secret.encode("utf-8"), message.encode("utf-8"), hashlib.sha256)
    return mac.hexdigest()


def _signed_headers(client: SparrowClient, method: str, path: str, body_obj: Any, trace_id: str) -> dict:
    headers = {
        "Content-Type": "application/json",
        "Accept": "application/json",
        "X-Trace-Id": trace_id,
    }
    if not client.access_key:
        return headers
    body_json = "" if body_obj is None else json.dumps(body_obj, ensure_ascii=False, separators=(",", ":"))
    ts = int(time.time())
    body_digest = _sha256_hex(body_json.encode("utf-8"))
    to_sign = f"{ts}\n{method.upper()}\n{path}\n{body_digest}"
    signature = _hmac_sha256_hex(client.secret_key, to_sign)
    headers.update({
        "X-Sparrow-Access-Key": client.access_key,
        "X-Sparrow-Timestamp": str(ts),
        "X-Sparrow-Signature": signature,
        "X-Sparrow-Signature-Method": "HmacSHA256",
    })
    return headers


# -------------------- 公开 API --------------------

def submit_delay_message(
    client: SparrowClient,
    *,
    topic: str,
    delay_seconds: int,
    body: Any,
    callback_url: Optional[str] = None,
    namespace_id: Optional[int] = None,
    trace_id: Optional[str] = None,
) -> int:
    """提交延时消息

    :param client: :class:`SparrowClient`
    :param topic: 消息主题
    :param delay_seconds: 延时秒数（int）。需要更细粒度可用 ms 自行乘 1000 修改此处。
    :param body: 消息体对象（可被 json.dumps 序列化）
    :param callback_url: 到期回调 URL
    :param namespace_id: 覆盖 client 级默认 namespace_id
    :param trace_id: 自定义 trace_id，不填自动生成 UUID
    :return: msgId (int)
    """
    if not topic:
        raise ValueError("topic 不能为空")
    ns = namespace_id if namespace_id is not None else client.namespace_id
    tid = trace_id if trace_id else uuid.uuid4().hex

    payload = {
        "topic": topic,
        "delayMs": max(0, int(delay_seconds) * 1000),
        "namespaceId": ns,
        "body": json.dumps(body, ensure_ascii=False) if body is not None else "",
    }
    if callback_url:
        payload["callbackUrl"] = callback_url

    path = "/api/delay-message/submit"
    headers = _signed_headers(client, "POST", path, payload, tid)
    url = client.base_url() + path
    resp = client._session.post(url, headers=headers, data=json.dumps(payload, ensure_ascii=False),
                                timeout=client.timeout)
    resp.raise_for_status()
    data = resp.json()
    code = data.get("code", 0)
    if str(code) not in ("0", "200") and int(code) not in (0, 200):
        raise RuntimeError(f"Sparrow 提交失败: {data}")
    result = data.get("data") or {}
    msg_id = result.get("msgId") if isinstance(result, dict) else result
    if msg_id is None:
        raise RuntimeError(f"Sparrow 返回无 msgId: {data}")
    return int(msg_id)


def cancel_delay_message(client: SparrowClient, msg_id: int, *, trace_id: Optional[str] = None) -> bool:
    """取消延时消息（msgId 存在且已取消成功返回 True）"""
    tid = trace_id if trace_id else uuid.uuid4().hex
    path = f"/api/delay-message/cancel/{int(msg_id)}"
    headers = _signed_headers(client, "DELETE", path, None, tid)
    url = client.base_url() + path
    # 兼容 DELETE 语义（用 exchange 方式）
    resp = client._session.request("DELETE", url, headers=headers, timeout=client.timeout)
    resp.raise_for_status()
    data = resp.json()
    code = data.get("code", 0)
    return str(code) in ("0", "200") or int(code) in (0, 200)


__all__ = ["SparrowClient", "submit_delay_message", "cancel_delay_message"]
