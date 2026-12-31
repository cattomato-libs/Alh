package com.github.catomat0.aoploghelper.logging;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * Configuration for the AOP logging aspect.
 *
 * <pre>
 * alh:
 *   logging:
 *     enabled: true
 *     auto: true             # false 면 @LogExecution 을 붙인 곳만 로깅
 *     pointcut: "execution(* com..*Service*.*(..)) || execution(* com..*Controller*.*(..))"
 *     log-args: false        # 파라미터 로깅 (기본 off — 본문/개인정보가 로그에 남을 수 있음)
 *     log-result: false      # 반환값 로깅 (payload 큰 경우 부하 주의)
 *     slow-threshold-ms: 500 # 이 값 초과 시 WARN 으로 로깅
 *     mask-keywords:         # 민감정보 마스킹 대상 키워드 (부분 일치, 대소문자 무시)
 *       - password
 *       - passwd
 *       - secret
 *       - token
 *       - accessToken
 *       - refreshToken
 *       - authorization
 *       - apiKey
 *       - creditCard
 *       - ssn
 * </pre>
 */
@ConfigurationProperties(prefix = "alh.logging")
public class AlhLoggingProperties {

    private boolean enabled = true;

    /** When false, only code annotated with {@code @LogExecution} is logged and the pointcut is ignored. */
    private boolean auto = true;

    /** While this default is in effect, {@link StereotypePointcut} applies as well. */
    public static final String DEFAULT_POINTCUT =
            "(execution(* *..*Service*.*(..)) || execution(* *..*Controller*.*(..)))"
                    // Oah token services take raw tokens / OAuth codes as plain String arguments.
                    + " && !within(com.github.catomat0.oauthhelper..*)";

    private String pointcut = DEFAULT_POINTCUT;

    private boolean logArgs = false;
    private boolean logResult = false;

    private long slowThresholdMs = 500L;

    private List<String> maskKeywords = new ArrayList<>(List.of(
            "password", "passwd", "pwd", "secret", "token",
            "accessToken", "refreshToken", "authorization", "apiKey",
            "creditCard", "ssn",
            "credential", "cookie", "privateKey", "codeVerifier", "authorizationCode", "sessionId", "jwt"
    ));

    /**
     * When true, applies regex-based masking for common PII (e-mail, KR mobile phone,
     * credit card, KR RRN) in addition to keyword-based masking.
     */
    private boolean maskPii = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isAuto() {
        return auto;
    }

    public void setAuto(boolean auto) {
        this.auto = auto;
    }

    public String getPointcut() {
        return pointcut;
    }

    public void setPointcut(String pointcut) {
        this.pointcut = pointcut;
    }

    public boolean isLogArgs() {
        return logArgs;
    }

    public void setLogArgs(boolean logArgs) {
        this.logArgs = logArgs;
    }

    public boolean isLogResult() {
        return logResult;
    }

    public void setLogResult(boolean logResult) {
        this.logResult = logResult;
    }

    public long getSlowThresholdMs() {
        return slowThresholdMs;
    }

    public void setSlowThresholdMs(long slowThresholdMs) {
        this.slowThresholdMs = slowThresholdMs;
    }

    public List<String> getMaskKeywords() {
        return maskKeywords;
    }

    public void setMaskKeywords(List<String> maskKeywords) {
        this.maskKeywords = maskKeywords;
    }

    public boolean isMaskPii() {
        return maskPii;
    }

    public void setMaskPii(boolean maskPii) {
        this.maskPii = maskPii;
    }
}
