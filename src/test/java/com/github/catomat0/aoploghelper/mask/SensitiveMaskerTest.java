package com.github.catomat0.aoploghelper.mask;

import com.github.catomat0.aoploghelper.logging.AlhLoggingProperties;
import com.github.catomat0.aoploghelper.logging.mask.SensitiveMasker;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

class SensitiveMaskerTest {

    private final SensitiveMasker masker = new SensitiveMasker(
            List.of("password", "token", "authorization"));

    @Test
    void masksSensitiveMapEntries() {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("username", "alice");
        input.put("password", "s3cret");
        input.put("accessToken", "xyz");

        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) masker.mask(input);

        assertThat(out.get("username")).isEqualTo("alice");
        assertThat(out.get("password")).isEqualTo("***");
        assertThat(out.get("accessToken")).isEqualTo("***");
    }

    @Test
    void masksKeyValueStrings() {
        String rendered = (String) masker.mask("User(id=1, password=abc, name=alice)");
        assertThat(rendered).contains("password=***");
        assertThat(rendered).contains("name=alice");
    }

    @Test
    void masksJsonStrings() {
        String rendered = (String) masker.mask("{\"authorization\":\"Bearer xxx\",\"role\":\"admin\"}");
        assertThat(rendered).contains("\"authorization\":\"***\"");
        assertThat(rendered).contains("\"role\":\"admin\"");
    }

    @Test
    void leavesNonSensitivePrimitivesUntouched() {
        assertThat(masker.mask(42)).isEqualTo(42);
        assertThat(masker.mask(true)).isEqualTo(true);
        assertThat(masker.mask(null)).isNull();
    }

    @Test
    void masksEmailAddresses() {
        String s = (String) masker.mask("contact alice@example.com about it");
        assertThat(s).contains("a***@***.com");
        assertThat(s).doesNotContain("alice@example.com");
    }

    @Test
    void masksKoreanMobilePhone() {
        String s = (String) masker.mask("phone: 010-1234-5678, back: 01098765432");
        assertThat(s).contains("010-****-5678");
        assertThat(s).contains("010-****-5432");
    }

    @Test
    void masksCreditCard() {
        String s = (String) masker.mask("card 4111-1111-1111-1234 charged");
        assertThat(s).contains("****-****-****-1234");
    }

    @Test
    void masksKoreanResidentNumber() {
        String s = (String) masker.mask("RRN 901231-1234567 registered");
        assertThat(s).contains("******-*******");
        assertThat(s).doesNotContain("901231-1234567");
    }

    @Test
    void keepsNumericUserIdsUntouched() {
        // Plain user ids must not be masked
        assertThat(masker.mask("userId=42")).isEqualTo("userId=42");
        assertThat(masker.mask("[id=100, name=alice]")).isEqualTo("[id=100, name=alice]");
    }

    @Test
    void sanitizeForLogStripsControlChars() {
        String out = masker.sanitizeForLog("line1\r\nERROR fake\tadmin");
        assertThat(out).doesNotContain("\n").doesNotContain("\r").doesNotContain("\t");
        assertThat(out).contains("\\r\\n").contains("\\t");
    }

    @Test
    void pointyKeywordsAreEscaped() {
        SensitiveMasker withMetaChars = new SensitiveMasker(List.of(".*", "password"));
        String out = (String) withMetaChars.mask("password=abc, name=alice");
        assertThat(out).contains("password=***");
        // '.*' as a literal keyword should not match everything
        assertThat(out).contains("name=alice");
    }

    private static final String JWT =
            "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI0MiJ9.c2lnbmF0dXJlLXZhbHVl";

    private final SensitiveMasker defaults =
            new SensitiveMasker(new AlhLoggingProperties().getMaskKeywords());

    @Test
    void masksBareJwtWithoutAnyKey() {
        assertThat(defaults.sanitizeForLog("[42, " + JWT + "]")).isEqualTo("[42, ***]");
        assertThat(defaults.sanitizeForLog("bad token '" + JWT + "' rejected")).isEqualTo("bad token '***' rejected");
        // JWE compact form, "dir" algorithm (empty second part)
        assertThat(defaults.sanitizeForLog("x eyJhbGciOiJkaXIifQ..aXY.Y2lwaGVy.dGFn y")).isEqualTo("x *** y");
    }

    @Test
    void masksAuthorizationSchemes() {
        assertThat(defaults.sanitizeForLog("Authorization=Bearer opaque-Token-123, id=1"))
                .isEqualTo("Authorization=***, id=1");
        assertThat(defaults.sanitizeForLog("header Bearer opaque-Token-123")).isEqualTo("header Bearer ***");
        assertThat(defaults.sanitizeForLog("header Basic dXNlcjpwYXNz")).isEqualTo("header Basic ***");
        assertThat(defaults.sanitizeForLog("Bearer authentication is required"))
                .isEqualTo("Bearer authentication is required");
    }

    @Test
    void masksCompoundNames() {
        assertThat(defaults.sanitizeForLog("signupToken=a1, clientSecret=b2, client_secret=c3, api_key=d4, userPwd=e5"))
                .isEqualTo("signupToken=***, clientSecret=***, client_secret=***, api_key=***, userPwd=***");
        assertThat(defaults.sanitizeForLog("{\"new_password\": \"a\\\"b, c\", \"otpToken\":123, \"id\":1}"))
                .isEqualTo("{\"new_password\":\"***\", \"otpToken\":\"***\", \"id\":1}");
    }

    @Test
    void shortKeywordsDoNotMatchInsideWords() {
        String harmless = "className=Foo, businessNumber=77";
        assertThat(defaults.sanitizeForLog(harmless)).isEqualTo(harmless);
    }

    @Test
    void masksSecretNestedInsideNonSensitiveValue() {
        assertThat(defaults.sanitizeForLog("req=Login(password=abc, id=1)")).isEqualTo("req=Login(password=***, id=1)");
    }

    record Login(String id, String password) {}

    record Wrapper(Login login, List<Login> others) {}

    static class HidesSecret {
        final String password = "never-rendered";

        @Override
        public String toString() {
            return "HidesSecret";
        }
    }

    @Test
    void masksWholeDtoSecretEvenWithDelimiters() {
        Wrapper dto = new Wrapper(new Login("a", "p@ss) w,ord 1"), List.of(new Login("b", "x y]z")));
        assertThat(defaults.maskArgs(new Object[]{dto}).toString()).isEqualTo(
                "[Wrapper[login=Login[id=a, password=***], others=[Login[id=b, password=***]]]]");
    }

    @Test
    void neverRendersFieldsHiddenByToString() {
        assertThat(defaults.maskArgs(new Object[]{new HidesSecret()}).toString()).isEqualTo("[HidesSecret]");
    }

    @Test
    void hugeInputStaysLinear() {
        for (String huge : List.of("a".repeat(500_000), "eyJ".repeat(150_000), "a=".repeat(200_000),
                "\"password\":\"" + "\\a".repeat(200_000), " ".repeat(500_000), "1 ".repeat(200_000))) {
            assertTimeoutPreemptively(Duration.ofSeconds(5), () -> defaults.sanitizeForLog(huge));
        }
    }

    @Test
    void piiDisabledSwitchesOff() {
        SensitiveMasker off = new SensitiveMasker(List.of("password"), false);
        String out = (String) off.mask("email alice@example.com");
        assertThat(out).contains("alice@example.com");
    }
}
