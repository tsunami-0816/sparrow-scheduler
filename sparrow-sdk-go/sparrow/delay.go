// Package sparrow 提供最基础的 Sparrow Scheduler 延时消息 Go SDK：
//
//   - SubmitDelayMessage 提交延时消息（自动生成 trace_id、HMAC-SHA256 签名）
//   - CancelDelayMessage 取消延时消息
//
// 使用示例：
//
//	package main
//
//	import (
//	    "context"
//	    "log"
//	    sdk "github.com/sparrow-scheduler/sparrow-sdk-go/sparrow"
//	)
//
//	func main() {
//	    client := sdk.NewClient(sdk.Config{
//	        Endpoint:    "http://localhost:8080",
//	        AccessKey:   "demo",
//	        SecretKey:   "change-me",
//	        NamespaceID: 1,
//	    })
//
//	    msgID, err := client.SubmitDelayMessage(context.Background(), sdk.SubmitReq{
//	        Topic:       "order_timeout",
//	        DelaySeconds: 300, // 5 min
//	        Body:        map[string]any{"order_id": "A123", "user_id": 1},
//	        CallbackURL: "https://biz.example.com/internal/sparrow/callback",
//	    })
//	    if err != nil {
//	        log.Fatal(err)
//	    }
//	    log.Println("msg_id =", msgID)
//	}
package sparrow

import (
	"bytes"
	"context"
	"crypto/hmac"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strings"
	"sync"
	"time"

	"github.com/google/uuid"
)

// Config Sparrow 客户端配置
type Config struct {
	Endpoint    string        // 例: http://localhost:8080
	AccessKey   string        // 留空表示不启用 HMAC 签名
	SecretKey   string
	NamespaceID int64         // 默认命名空间
	Timeout     time.Duration // HTTP 客户端总超时，0=默认 11s
}

// Client 最基础 HTTP 客户端（并发安全）
type Client struct {
	cfg    Config
	base   string
	httpC  *http.Client
	mu     sync.Mutex
}

// SubmitReq 提交延时消息参数
type SubmitReq struct {
	Topic        string
	DelaySeconds int64           // 延时时长（秒）
	Body         any             // 任意可 JSON 序列化对象
	CallbackURL  string          // 可选
	NamespaceID  *int64          // 覆盖全局命名空间，nil 走配置默认
	TraceID      string          // 不填自动生成 UUID
}

// NewClient 创建 Client
func NewClient(cfg Config) *Client {
	if cfg.Timeout == 0 {
		cfg.Timeout = 11 * time.Second
	}
	return &Client{
		cfg:   cfg,
		base:  strings.TrimRight(cfg.Endpoint, "/"),
		httpC: &http.Client{Timeout: cfg.Timeout},
	}
}

// SubmitDelayMessage 提交延时消息，返回 msgId (int64)
func (c *Client) SubmitDelayMessage(ctx context.Context, req SubmitReq) (int64, error) {
	if req.Topic == "" {
		return 0, fmt.Errorf("sparrow: topic 不能为空")
	}
	ns := c.cfg.NamespaceID
	if req.NamespaceID != nil {
		ns = *req.NamespaceID
	}
	tid := req.TraceID
	if tid == "" {
		tid = strings.ReplaceAll(uuid.New().String(), "-", "")
	}

	bodyJSON, err := json.Marshal(req.Body)
	if err != nil {
		return 0, fmt.Errorf("sparrow: body 序列化失败: %w", err)
	}

	payload := map[string]any{
		"topic":       req.Topic,
		"delayMs":     max(0, req.DelaySeconds) * 1000,
		"namespaceId": ns,
		"body":        string(bodyJSON),
	}
	if req.CallbackURL != "" {
		payload["callbackUrl"] = req.CallbackURL
	}
	payloadBytes, err := json.Marshal(payload)
	if err != nil {
		return 0, err
	}

	path := "/api/delay-message/submit"
	headers := c.buildAuthHeaders("POST", path, payloadBytes, tid)
	httpReq, err := http.NewRequestWithContext(ctx, http.MethodPost, c.base+path, bytes.NewReader(payloadBytes))
	if err != nil {
		return 0, err
	}
	for k, v := range headers {
		httpReq.Header.Set(k, v[0])
	}

	resp, err := c.httpC.Do(httpReq)
	if err != nil {
		return 0, fmt.Errorf("sparrow: 请求失败: %w", err)
	}
	defer resp.Body.Close()

	raw, err := io.ReadAll(resp.Body)
	if err != nil {
		return 0, err
	}
	if resp.StatusCode >= 400 {
		return 0, fmt.Errorf("sparrow: HTTP %d, body=%s", resp.StatusCode, string(raw))
	}
	var out genericResp
	if err := json.Unmarshal(raw, &out); err != nil {
		return 0, fmt.Errorf("sparrow: 解析响应失败: %w, body=%s", err, string(raw))
	}
	if !out.ok() {
		return 0, fmt.Errorf("sparrow: 响应错误: %s", string(raw))
	}
	return out.msgID()
}

// CancelDelayMessage 取消延时消息
func (c *Client) CancelDelayMessage(ctx context.Context, msgID int64) (bool, error) {
	tid := strings.ReplaceAll(uuid.New().String(), "-", "")
	path := fmt.Sprintf("/api/delay-message/cancel/%d", msgID)
	headers := c.buildAuthHeaders(http.MethodDelete, path, nil, tid)

	uri, err := url.Parse(c.base + path)
	if err != nil {
		return false, err
	}
	httpReq, err := http.NewRequestWithContext(ctx, http.MethodDelete, uri.String(), nil)
	if err != nil {
		return false, err
	}
	for k, v := range headers {
		httpReq.Header.Set(k, v[0])
	}
	resp, err := c.httpC.Do(httpReq)
	if err != nil {
		return false, fmt.Errorf("sparrow: cancel 请求失败: %w", err)
	}
	defer resp.Body.Close()
	raw, err := io.ReadAll(resp.Body)
	if err != nil {
		return false, err
	}
	if resp.StatusCode >= 400 {
		return false, fmt.Errorf("sparrow: HTTP %d, body=%s", resp.StatusCode, string(raw))
	}
	var out genericResp
	if err := json.Unmarshal(raw, &out); err != nil {
		return false, err
	}
	return out.ok(), nil
}

// -------------------- 鉴权头 --------------------

func (c *Client) buildAuthHeaders(method, path string, body []byte, traceID string) http.Header {
	h := http.Header{}
	h.Set("Content-Type", "application/json")
	h.Set("Accept", "application/json")
	h.Set("X-Trace-Id", traceID)
	if c.cfg.AccessKey == "" {
		return h
	}
	bodyDigest := sha256Hex(body)
	ts := time.Now().Unix()
	toSign := fmt.Sprintf("%d\n%s\n%s\n%s", ts, strings.ToUpper(method), path, bodyDigest)
	signature := hmacSHA256Hex(c.cfg.SecretKey, toSign)
	h.Set("X-Sparrow-Access-Key", c.cfg.AccessKey)
	h.Set("X-Sparrow-Timestamp", fmt.Sprintf("%d", ts))
	h.Set("X-Sparrow-Signature", signature)
	h.Set("X-Sparrow-Signature-Method", "HmacSHA256")
	return h
}

func sha256Hex(b []byte) string {
	s := sha256.Sum256(b)
	return hex.EncodeToString(s[:])
}

func hmacSHA256Hex(key, message string) string {
	mac := hmac.New(sha256.New, []byte(key))
	mac.Write([]byte(message))
	return hex.EncodeToString(mac.Sum(nil))
}

func max(a, b int64) int64 {
	if a > b {
		return a
	}
	return b
}

// -------------------- 响应解析 --------------------

type genericResp struct {
	Code any            `json:"code"`
	Data map[string]any `json:"data"`
}

func (g genericResp) ok() bool {
	switch v := g.Code.(type) {
	case nil:
		return true
	case float64:
		return v == 0 || v == 200
	case int64:
		return v == 0 || v == 200
	case string:
		return v == "0" || v == "200"
	}
	return false
}

func (g genericResp) msgID() (int64, error) {
	v, exist := g.Data["msgId"]
	if !exist {
		return 0, fmt.Errorf("响应无 msgId")
	}
	switch x := v.(type) {
	case float64:
		return int64(x), nil
	case int64:
		return x, nil
	case string:
		var id int64
		_, err := fmt.Sscanf(x, "%d", &id)
		if err != nil {
			return 0, fmt.Errorf("msgId 无法转数字: %s", x)
		}
		return id, nil
	}
	return 0, fmt.Errorf("msgId 类型不支持: %T", v)
}
