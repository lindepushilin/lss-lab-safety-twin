package com.hjc.lss.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 业务配置（前缀 {@code lss}）。
 *
 * <p>外层用普通 JavaBean，便于按 {@code lss.xxx} 分段绑定；各子项用 record，
 * 保证注入后不可变，避免运行期被误改。字段注释标注了对应的需求条目或业务规则。</p>
 */
@ConfigurationProperties(prefix = "lss")
public class LssProperties {

    /** JWT 配置 */
    private Jwt jwt = new Jwt("", 120, 7);
    /** 落库加密配置 */
    private Crypto crypto = new Crypto("");
    /** 登录安全配置 */
    private Auth auth = new Auth(5, 10);
    /** MQTT 接入配置 */
    private Mqtt mqtt = new Mqtt(false, "", "", "", "", 1);
    /** 遥测链路配置 */
    private Telemetry telemetry = new Telemetry("h2", "", "", "", 30, 1, 300, 0.30);
    /** 告警配置 */
    private Alarm alarm = new Alarm(10, 300, 90);
    /** 通知渠道配置 */
    private Notify notify = new Notify("", "", 3000, 2);
    /** 文件存储配置 */
    private Storage storage = new Storage("./data/uploads");

    /** JWT：访问令牌 2h、刷新令牌 7d（SRS 4.2（3）） */
    public record Jwt(String secret, int accessTtlMinutes, int refreshTtlDays) {
    }

    /** AES-256 密钥（32 字节 Base64），用于手机号与网关密钥加密（SRS 4.2（5）） */
    public record Crypto(String aesKey) {
    }

    /** 登录失败锁定策略（SRS 4.2（3）：5 次 / 10 分钟） */
    public record Auth(int maxFailCount, int lockMinutes) {
    }

    /** MQTT 接入：TLS 8883，禁用 1883 明文（SRS 2.4（3）） */
    public record Mqtt(boolean enabled, String brokerUrl, String clientId, String username,
                       String password, int qos) {
    }

    /**
     * 遥测链路配置。
     *
     * @param store                     存储实现：h2（演示）/ tdengine（生产）
     * @param tdengineUrl               TDengine REST 连接串
     * @param tdengineUser              TDengine 用户名
     * @param tdenginePassword          TDengine 口令
     * @param rawRetentionDays          原始数据保留天数（BR-007：30 天）
     * @param maxWritePerSecond         单测点写入频率上限（BR-009：1 条/秒）
     * @param timestampToleranceSeconds 时间戳容差（BR-003：300 秒）
     * @param maxJumpRatio              跳变幅度阈值，超过则标记可疑值
     */
    public record Telemetry(String store, String tdengineUrl, String tdengineUser, String tdenginePassword,
                            int rawRetentionDays, int maxWritePerSecond,
                            int timestampToleranceSeconds, double maxJumpRatio) {
    }

    /**
     * 告警配置。
     *
     * @param confirmTimeoutMinutes 未确认自动升级时长（BR-006：10 分钟）
     * @param mergeWindowSeconds    去抖合并窗口（BR-005：300 秒）
     * @param gatewayOfflineSeconds 心跳超时判离线（BR-010：90 秒）
     */
    public record Alarm(int confirmTimeoutMinutes, int mergeWindowSeconds, int gatewayOfflineSeconds) {
    }

    /**
     * 通知渠道配置。
     *
     * @param wecomWebhook 企业微信机器人地址，空表示未开通
     * @param smsUrl       短信网关地址，空表示未开通
     * @param timeoutMs    单次调用超时，超过即重试（UC-M03-002 异常流 4a）
     * @param retryTimes   失败重试次数（SRS 表 5-3：重试 2 次）
     */
    public record Notify(String wecomWebhook, String smsUrl, int timeoutMs, int retryTimes) {
    }

    /** 文件存储根目录：平面图与现场照片 */
    public record Storage(String root) {
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Crypto getCrypto() {
        return crypto;
    }

    public void setCrypto(Crypto crypto) {
        this.crypto = crypto;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth;
    }

    public Mqtt getMqtt() {
        return mqtt;
    }

    public void setMqtt(Mqtt mqtt) {
        this.mqtt = mqtt;
    }

    public Telemetry getTelemetry() {
        return telemetry;
    }

    public void setTelemetry(Telemetry telemetry) {
        this.telemetry = telemetry;
    }

    public Alarm getAlarm() {
        return alarm;
    }

    public void setAlarm(Alarm alarm) {
        this.alarm = alarm;
    }

    public Notify getNotify() {
        return notify;
    }

    public void setNotify(Notify notify) {
        this.notify = notify;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }
}
