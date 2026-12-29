package com.github.catomat0.aoploghelper.logging.mask;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Best-effort masker used when logging method arguments, return values and exception messages.
 * <p>
 * Two independent layers:
 * <ul>
 *   <li><b>Keyword layer</b> — {@link Map} entries and {@code key=value} / {@code "key":"value"}
 *       string pairs whose key contains any configured keyword are replaced with {@code "***"}.</li>
 *   <li><b>PII layer</b> — regex-based masking for e-mail, phone numbers, credit cards and
 *       Korean resident-registration numbers, applied to any string content.</li>
 * </ul>
 * On top of those, {@link #sanitizeForLog(String)} also strips control characters
 * ({@code \n}, {@code \r}, {@code \t}, ESC) to defeat log-line injection.
 * <p>
 * This is NOT a security boundary — do not rely on it to sanitize data leaving the process.
 */
public class SensitiveMasker {

    private static final String MASK = "***";

    // Keys are matched on their own (one attempt per word, possessive) so that a huge argument
    // stays linear to scan. The value is consumed separately, only when the key is sensitive.
    private static final Pattern KV_KEY = Pattern.compile("(?<![\\w.\\-])([\\w.\\-]++)\\s*+=\\s*+");
    private static final Pattern JSON_KEY = Pattern.compile("\"([\\w.\\-]{1,64})\"\\s*+:\\s*+");
    private static final Pattern BARE_VALUE = Pattern.compile("(?:(?i:Bearer|Basic)\\s++)?[^,\\s)\\]}]++");

    // JWS (3 parts) and JWE (5 parts): the header always starts with base64url('{"') = "eyJ".
    private static final Pattern JWT = Pattern.compile(
            "(?<![A-Za-z0-9_\\-])eyJ[A-Za-z0-9_\\-]{5,}+(?:\\.[A-Za-z0-9_\\-]*+){2,4}");
    // Opaque credentials. The lookahead keeps prose such as "Bearer authentication" readable.
    private static final Pattern AUTH_SCHEME = Pattern.compile(
            "\\b((?i:Bearer|Basic))\\s++(?=[A-Za-z0-9._~+/\\-]+[A-Z0-9=])[A-Za-z0-9._~+/=\\-]{8,}+");

    // Shorter keywords (ssn, pwd, jwt) must start a word, otherwise "className" would match "ssn".
    private static final int MIN_CONTAINS_LENGTH = 5;
    private static final int MAX_DEPTH = 3;

    private final Set<String> keywords;
    private final boolean piiEnabled;
    private final List<PiiRule> piiRules;

    public SensitiveMasker(Collection<String> keywords) {
        this(keywords, true);
    }

    public SensitiveMasker(Collection<String> keywords, boolean piiEnabled) {
        this.keywords = new HashSet<>();
        for (String k : keywords) {
            if (k != null && !k.isBlank()) {
                this.keywords.add(k.toLowerCase(Locale.ROOT));
            }
        }
        this.piiEnabled = piiEnabled;
        this.piiRules = piiEnabled ? defaultPiiRules() : List.of();
    }

    public Object mask(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof CharSequence cs) {
            return maskString(cs.toString());
        }
        if (value instanceof Map<?, ?> map) {
            return maskMap(map);
        }
        if (value instanceof Collection<?> collection) {
            return maskCollection(collection);
        }
        if (value.getClass().isArray()) {
            return maskString(String.valueOf(value));
        }
        return maskObject(value);
    }

    /**
     * Whether a field, parameter or header name denotes a secret, e.g. {@code signupToken},
     * {@code client_secret} or {@code X-Api-Key}.
     */
    public boolean isSensitiveName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String normalized = normalize(name);
        String lower = name.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (kw.length() >= MIN_CONTAINS_LENGTH) {
                String normalizedKeyword = normalize(kw);
                if (!normalizedKeyword.isEmpty() && normalized.contains(normalizedKeyword)) {
                    return true;
                }
            } else if (startsWord(name, lower, kw)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Runs full masking and then strips control characters so the result is safe to embed in a
     * single log line. Use this on any string that mixes user-controlled content into the log.
     */
    public String sanitizeForLog(String input) {
        if (input == null) {
            return "";
        }
        return stripControlChars(maskString(input));
    }

    public List<Object> maskArgs(Object[] args) {
        if (args == null || args.length == 0) {
            return List.of();
        }
        return java.util.Arrays.stream(args).map(this::mask).toList();
    }

    private Object maskCollection(Collection<?> collection) {
        return collection.stream().map(this::mask).toList();
    }

    private Object maskMap(Map<?, ?> map) {
        Map<Object, Object> out = new LinkedHashMap<>(map.size());
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Object key = entry.getKey();
            if (key != null && isSensitiveKey(key.toString())) {
                out.put(key, MASK);
            } else {
                out.put(key, mask(entry.getValue()));
            }
        }
        return out;
    }

    /**
     * Masks {@code name=value} for the sensitive fields of a DTO / record. The real field value is
     * used, so secrets containing spaces, commas or brackets are removed completely. Only the
     * object's own {@code toString()} output is ever rendered: fields it hides stay hidden.
     */
    private Object maskObject(Object value) {
        if (!isApplicationType(value.getClass())) {
            return value;
        }
        Set<String> secrets = new HashSet<>();
        collectSecrets(value, secrets, 0);
        if (secrets.isEmpty()) {
            return value;
        }
        String rendered = String.valueOf(value);
        List<String> longestFirst = new ArrayList<>(secrets);
        longestFirst.sort(Comparator.comparingInt(String::length).reversed());
        for (String secret : longestFirst) {
            rendered = rendered.replace(secret, secret.substring(0, secret.indexOf('=') + 1) + MASK);
        }
        return rendered;
    }

    private void collectSecrets(Object target, Set<String> out, int depth) {
        if (target == null || depth > MAX_DEPTH) {
            return;
        }
        if (target instanceof Collection<?> collection) {
            // Iterating anything else (e.g. a lazy ORM collection) could trigger a query.
            if (target.getClass().getName().startsWith("java.util.")) {
                for (Object element : collection) {
                    collectSecrets(element, out, depth + 1);
                }
            }
            return;
        }
        if (!isApplicationType(target.getClass())) {
            return;
        }
        for (Field field : FIELDS.get(target.getClass())) {
            Object value;
            try {
                value = field.get(target);
            } catch (IllegalAccessException e) {
                continue;
            }
            if (value instanceof CharSequence || value instanceof Number) {
                if (isSensitiveName(field.getName()) && !value.toString().isEmpty()) {
                    out.add(field.getName() + "=" + value);
                }
            } else {
                collectSecrets(value, out, depth + 1);
            }
        }
    }

    private static final ClassValue<List<Field>> FIELDS = new ClassValue<>() {
        @Override
        protected List<Field> computeValue(Class<?> type) {
            List<Field> fields = new ArrayList<>();
            for (Class<?> c = type; c != null && isApplicationType(c); c = c.getSuperclass()) {
                for (Field field : c.getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers())
                            && !field.getType().isPrimitive()
                            && field.trySetAccessible()) {
                        fields.add(field);
                    }
                }
            }
            return List.copyOf(fields);
        }
    };

    private static boolean isApplicationType(Class<?> type) {
        String name = type.getName();
        return !type.isEnum() && !type.isArray()
                && !name.startsWith("java.") && !name.startsWith("javax.")
                && !name.startsWith("jakarta.") && !name.startsWith("jdk.")
                && !name.startsWith("sun.") && !name.startsWith("com.sun.")
                && !name.startsWith("org.springframework.") && !name.startsWith("org.apache.")
                && !name.startsWith("org.hibernate.");
    }

    private String maskString(String input) {
        String result = JWT.matcher(input).replaceAll(MASK);
        result = maskKeyed(result, JSON_KEY, true);
        result = maskKeyed(result, KV_KEY, false);
        result = AUTH_SCHEME.matcher(result).replaceAll("$1 " + MASK);
        for (PiiRule rule : piiRules) {
            Matcher m = rule.pattern.matcher(result);
            result = m.replaceAll(match -> rule.replacement.apply(match));
        }
        return result;
    }

    private String maskKeyed(String input, Pattern keyPattern, boolean json) {
        Matcher m = keyPattern.matcher(input);
        StringBuilder out = null;
        int copied = 0;
        int from = 0;
        while (from <= input.length() && m.find(from)) {
            from = m.end();
            if (!isSensitiveName(m.group(1))) {
                continue;
            }
            int valueEnd = valueEnd(input, m.end());
            if (valueEnd == m.end()) {
                continue;
            }
            if (out == null) {
                out = new StringBuilder(input.length());
            }
            out.append(input, copied, m.start()).append(json
                    ? "\"" + m.group(1) + "\":\"" + MASK + "\""
                    : m.group(1) + "=" + MASK);
            copied = valueEnd;
            from = valueEnd;
        }
        return out == null ? input : out.append(input, copied, input.length()).toString();
    }

    private static int valueEnd(String input, int start) {
        if (start < input.length() && (input.charAt(start) == '"' || input.charAt(start) == '\'')) {
            char quote = input.charAt(start);
            for (int i = start + 1; i < input.length(); i++) {
                char c = input.charAt(i);
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    return i + 1;
                }
            }
            return input.length(); // unterminated (truncated) string: mask the rest
        }
        Matcher m = BARE_VALUE.matcher(input).region(start, input.length());
        return m.lookingAt() ? m.end() : start;
    }

    private static String normalize(String name) {
        return name.toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(".", "");
    }

    private static boolean startsWord(String name, String lower, String keyword) {
        for (int i = lower.indexOf(keyword); i >= 0; i = lower.indexOf(keyword, i + 1)) {
            if (i == 0 || !Character.isLetter(name.charAt(i - 1))
                    || (Character.isUpperCase(name.charAt(i)) && Character.isLowerCase(name.charAt(i - 1)))) {
                return true;
            }
        }
        return false;
    }

    private boolean isSensitiveKey(String key) {
        if (isSensitiveName(key)) {
            return true;
        }
        String lower = key.toLowerCase(Locale.ROOT);
        for (String kw : keywords) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private static String stripControlChars(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') out.append("\\n");
            else if (c == '\r') out.append("\\r");
            else if (c == '\t') out.append("\\t");
            else if (c == 0x1B) out.append("\\e");
            else if (c < 0x20 || c == 0x7F) out.append('?');
            else out.append(c);
        }
        return out.toString();
    }

    boolean isPiiEnabled() {
        return piiEnabled;
    }

    private static List<PiiRule> defaultPiiRules() {
        List<PiiRule> rules = new ArrayList<>();

        // Email — keep first char and TLD: alice@example.com -> a***@***.com
        rules.add(new PiiRule(
                Pattern.compile("(?<![A-Za-z0-9._%+-])([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*+@[A-Za-z0-9.-]+\\.([A-Za-z]{2,})"),
                m -> m.group(1) + "***@***." + m.group(2)
        ));

        // Korean resident registration number (주민등록번호) — full mask
        rules.add(new PiiRule(
                Pattern.compile("\\b\\d{6}-?[1-4]\\d{6}\\b"),
                m -> "******-*******"
        ));

        // Credit card (13–19 digits, optional separators) — keep last 4
        rules.add(new PiiRule(
                Pattern.compile("\\b(?:\\d[ -]?){12,18}\\d\\b"),
                m -> {
                    String digits = m.group().replaceAll("[ -]", "");
                    if (digits.length() < 13 || digits.length() > 19) return m.group();
                    String tail = digits.substring(digits.length() - 4);
                    return "****-****-****-" + tail;
                }
        ));

        // Korean mobile number — 010-1234-5678 / 01012345678
        rules.add(new PiiRule(
                Pattern.compile("\\b01[016789][ -]?\\d{3,4}[ -]?\\d{4}\\b"),
                m -> {
                    String digits = m.group().replaceAll("[ -]", "");
                    return digits.substring(0, 3) + "-****-" + digits.substring(digits.length() - 4);
                }
        ));

        return rules;
    }

    private record PiiRule(Pattern pattern, Function<MatchResult, String> replacement) {
    }
}
