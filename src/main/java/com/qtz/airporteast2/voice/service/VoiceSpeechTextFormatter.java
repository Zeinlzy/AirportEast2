package com.qtz.airporteast2.voice.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
public class VoiceSpeechTextFormatter {

    private static final Pattern CODE_FENCE_PATTERN = Pattern.compile("```[\\s\\S]*?```");
    private static final Pattern INLINE_CODE_PATTERN = Pattern.compile("`([^`]*)`");
    private static final Pattern MARKDOWN_PREFIX_PATTERN = Pattern.compile("^\\s{0,3}(#{1,6}|[-*+]|\\d+[.)]|>)\\s*");
    private static final Pattern MARKDOWN_SYMBOL_PATTERN = Pattern.compile("[*_~`#|]+");
    private static final Pattern BRACKET_SYMBOL_PATTERN = Pattern.compile("[\\[\\]{}<>]");
    private static final Pattern SYMBOL_DASH_PATTERN = Pattern.compile("\\s+-\\s+");
    private static final Pattern MULTI_DASH_PATTERN = Pattern.compile("-{2,}");
    private static final Pattern MULTI_SPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern BULLET_PATTERN = Pattern.compile("[•●▪■◆◇]");
    private static final Pattern REPEAT_COMMA_PATTERN = Pattern.compile("[,，]{2,}");
    private static final Pattern REPEAT_PERIOD_PATTERN = Pattern.compile("[。.!！?？]{2,}");
    private static final Pattern COMMA_BEFORE_END_PATTERN = Pattern.compile("，+([。！？!?；;])");
    private static final Pattern COMMA_AFTER_COLON_PATTERN = Pattern.compile("([：:])，+");
    private static final Pattern COMMA_AFTER_END_PATTERN = Pattern.compile("([。！？!?；;])，+");
    private static final Pattern LEADING_PUNCT_PATTERN = Pattern.compile("^[，。！？!?；;：:、\\s]+");
    private static final Pattern CONTACT_LABELED_DIGITS_PATTERN = Pattern.compile(
            "((?:联系方式|联系电话|电话|手机号|手机|热线|客服|工号|编号|订单号|票号|账号|卡号|验证码|邮编|身份证号?)\\s*[:：]?\\s*)(\\d{5,20})");
    private static final Pattern QQ_PATTERN = Pattern.compile("((?i:qq)\\s*[:：]?\\s*)(\\d{5,12})");
    private static final Pattern WECHAT_PATTERN = Pattern.compile("((?:微信|微信号|(?i:vx|wx))\\s*[:：]?\\s*)([A-Za-z0-9_-]{5,24})");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("(?<!\\d)(1\\d{10})(?!\\d)");
    private static final Pattern LANDLINE_PATTERN = Pattern.compile("(?<!\\d)(0\\d{2,3}-?\\d{7,8})(?!\\d)");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("([A-Za-z0-9._%+-]{2,64})@([A-Za-z0-9.-]{2,253}\\.[A-Za-z]{2,24})");
    private static final Pattern PILE_CODE_PATTERN = Pattern.compile("(?i)\\bZ(\\d{1,6})\\b");
    private static final Pattern CONTROL_POINT_CODE_PATTERN = Pattern.compile("(?i)\\b(SDCPI|SDBM|HZ|JM|D|B|S|F)(\\d{1,6})\\b");
    private static final Pattern STRUCTURED_DECIMAL_PATTERN = Pattern.compile(
            "((?:坐标\\s*)?[XY]|高程|标高)\\s*[:：]?\\s*(-?\\d{1,8}\\.\\d{1,8})");

    public String sanitizeForSpeech(String rawText) {
        if (!StringUtils.hasText(rawText)) {
            return "";
        }

        String text = CODE_FENCE_PATTERN.matcher(rawText).replaceAll(" ");
        text = INLINE_CODE_PATTERN.matcher(text).replaceAll("$1");

        StringBuilder builder = new StringBuilder(text.length());
        String normalizedLines = text.replace('\r', '\n');
        for (String line : normalizedLines.split("\n")) {
            String cleanedLine = MARKDOWN_PREFIX_PATTERN.matcher(line).replaceFirst("");
            cleanedLine = MARKDOWN_SYMBOL_PATTERN.matcher(cleanedLine).replaceAll("");
            cleanedLine = BRACKET_SYMBOL_PATTERN.matcher(cleanedLine).replaceAll(" ");
            cleanedLine = BULLET_PATTERN.matcher(cleanedLine).replaceAll(" ");
            cleanedLine = SYMBOL_DASH_PATTERN.matcher(cleanedLine).replaceAll("，");
            cleanedLine = MULTI_DASH_PATTERN.matcher(cleanedLine).replaceAll("，");
            cleanedLine = MULTI_SPACE_PATTERN.matcher(cleanedLine).replaceAll(" ").trim();
            if (!StringUtils.hasText(cleanedLine)) {
                continue;
            }
            if (builder.length() > 0 && shouldInsertComma(builder, cleanedLine)) {
                builder.append('，');
            }
            builder.append(cleanedLine);
        }

        String out = REPEAT_COMMA_PATTERN.matcher(builder.toString()).replaceAll("，");
        out = REPEAT_PERIOD_PATTERN.matcher(out).replaceAll("。");
        out = COMMA_BEFORE_END_PATTERN.matcher(out).replaceAll("$1");
        out = COMMA_AFTER_COLON_PATTERN.matcher(out).replaceAll("$1");
        out = COMMA_AFTER_END_PATTERN.matcher(out).replaceAll("$1");
        out = MULTI_SPACE_PATTERN.matcher(out).replaceAll(" ").trim();
        out = LEADING_PUNCT_PATTERN.matcher(out).replaceAll("");
        return out;
    }

    public String normalizeForTts(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }

        String out = text;
        out = replaceEmailsForTts(out);
        out = replaceGroupWithSpacing(out, CONTACT_LABELED_DIGITS_PATTERN, 2, true);
        out = replaceGroupWithSpacing(out, QQ_PATTERN, 2, true);
        out = replaceGroupWithSpacing(out, WECHAT_PATTERN, 2, false);
        out = replaceGroupWithSpacing(out, MOBILE_PATTERN, 1, true);
        out = replaceGroupWithSpacing(out, LANDLINE_PATTERN, 1, true);
        out = replacePileCodesForTts(out);
        out = replaceControlPointCodesForTts(out);
        out = replaceStructuredDecimalsForTts(out);
        return out;
    }

    private boolean shouldInsertComma(StringBuilder builder, String nextLine) {
        if (builder == null || builder.length() == 0) {
            return false;
        }
        char last = builder.charAt(builder.length() - 1);
        if (isSentenceBoundary(last) || isConnectorPunctuation(last)) {
            return false;
        }
        char first = firstNonWhitespace(nextLine);
        return !isPunctuation(first);
    }

    private boolean isSentenceBoundary(char c) {
        return c == '。' || c == '！' || c == '？' || c == '!' || c == '?';
    }

    private boolean isConnectorPunctuation(char c) {
        return c == '，' || c == ',' || c == '；' || c == ';' || c == '：' || c == ':' || c == '、';
    }

    private boolean isPunctuation(char c) {
        return isSentenceBoundary(c) || isConnectorPunctuation(c);
    }

    private char firstNonWhitespace(String text) {
        if (!StringUtils.hasText(text)) {
            return '\0';
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c)) {
                return c;
            }
        }
        return '\0';
    }

    private String replaceEmailsForTts(String text) {
        if (!StringUtils.hasText(text)) {
            return text;
        }
        Matcher matcher = EMAIL_PATTERN.matcher(text);
        StringBuffer sb = new StringBuffer(text.length() + 48);
        while (matcher.find()) {
            String local = matcher.group(1);
            String domain = matcher.group(2);
            String replacement = verbalizeEmail(local, domain);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String verbalizeEmail(String local, String domain) {
        String localPart = spellMixedToken(local);
        String domainPart = spellDomain(domain);
        return localPart + " 艾特 " + domainPart;
    }

    private String spellDomain(String domain) {
        if (!StringUtils.hasText(domain)) {
            return "";
        }
        String[] parts = domain.split("\\.");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (!StringUtils.hasText(part)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(" 点 ");
            }
            out.append(spellMixedToken(part));
        }
        return out.toString();
    }

    private String spellMixedToken(String token) {
        if (!StringUtils.hasText(token)) {
            return "";
        }
        StringBuilder out = new StringBuilder(token.length() * 3);
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (!(Character.isLetterOrDigit(c) || c == '_' || c == '-')) {
                continue;
            }
            String spoken = switch (c) {
                case '_' -> "下划线";
                case '-' -> "横杠";
                default -> String.valueOf(c);
            };
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(spoken);
        }
        return out.length() > 0 ? out.toString() : token;
    }

    private String replaceGroupWithSpacing(String text, Pattern pattern, int group, boolean digitsOnly) {
        if (!StringUtils.hasText(text) || pattern == null) {
            return text;
        }
        Matcher matcher = pattern.matcher(text);
        StringBuffer sb = new StringBuffer(text.length() + 32);
        while (matcher.find()) {
            String target = matcher.group(group);
            String replaced = digitsOnly ? spacedDigits(target) : spacedAlphaNum(target);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0).replace(target, replaced)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String spacedDigits(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (!StringUtils.hasText(digits)) {
            return raw;
        }
        StringBuilder out = new StringBuilder(digits.length() * 2);
        for (int i = 0; i < digits.length(); i++) {
            if (i > 0) {
                out.append(' ');
            }
            out.append(digits.charAt(i));
        }
        return out.toString();
    }

    private String spacedAlphaNum(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String cleaned = raw.replaceAll("\\s+", "");
        if (!StringUtils.hasText(cleaned)) {
            return raw;
        }
        StringBuilder out = new StringBuilder(cleaned.length() * 2);
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            if (!Character.isLetterOrDigit(c)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(c);
        }
        return out.length() > 0 ? out.toString() : raw;
    }

    private String replacePileCodesForTts(String text) {
        Matcher matcher = PILE_CODE_PATTERN.matcher(text);
        StringBuffer sb = new StringBuffer(text.length() + 16);
        while (matcher.find()) {
            String replacement = "Z " + spacedDigits(matcher.group(1));
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String replaceControlPointCodesForTts(String text) {
        Matcher matcher = CONTROL_POINT_CODE_PATTERN.matcher(text);
        StringBuffer sb = new StringBuffer(text.length() + 24);
        while (matcher.find()) {
            String replacement = spacedLetters(matcher.group(1).toUpperCase()) + " " + spacedDigits(matcher.group(2));
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String spacedLetters(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() * 2);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (!Character.isLetter(c)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(c);
        }
        return out.toString();
    }

    private String replaceStructuredDecimalsForTts(String text) {
        Matcher matcher = STRUCTURED_DECIMAL_PATTERN.matcher(text);
        StringBuffer sb = new StringBuffer(text.length() + 32);
        while (matcher.find()) {
            String replacement = matcher.group(1) + " " + verbalizeDecimal(matcher.group(2), 4);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private String verbalizeDecimal(String raw, int maxScale) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String value = raw.trim();
        boolean negative = value.startsWith("-");
        if (negative) {
            value = value.substring(1);
        }
        String[] parts = value.split("\\.", 2);
        long integerPart;
        try {
            integerPart = Long.parseLong(parts[0]);
        } catch (NumberFormatException ex) {
            return raw;
        }
        String decimalPart = parts.length > 1 ? parts[1] : "";
        if (decimalPart.length() > maxScale) {
            decimalPart = decimalPart.substring(0, maxScale);
        }

        StringBuilder out = new StringBuilder();
        if (negative) {
            out.append("负");
        }
        out.append(toChineseNumber(integerPart));
        if (StringUtils.hasText(decimalPart)) {
            out.append("点");
            for (int i = 0; i < decimalPart.length(); i++) {
                out.append(chineseDigit(decimalPart.charAt(i)));
            }
        }
        return out.toString();
    }

    private String toChineseNumber(long value) {
        if (value == 0) {
            return "零";
        }
        if (value >= 100_000_000L) {
            return String.valueOf(value);
        }
        long wan = value / 10_000L;
        int low = (int) (value % 10_000L);
        if (wan == 0) {
            return sectionToChinese(low);
        }
        String out = sectionToChinese((int) wan) + "万";
        if (low == 0) {
            return out;
        }
        return out + (low < 1000 ? "零" : "") + sectionToChinese(low);
    }

    private String sectionToChinese(int value) {
        String[] units = {"", "十", "百", "千"};
        StringBuilder out = new StringBuilder();
        boolean zeroPending = false;
        int divisor = 1000;
        for (int pos = 3; pos >= 0; pos--) {
            int digit = value / divisor;
            value %= divisor;
            divisor /= 10;
            if (digit == 0) {
                zeroPending = out.length() > 0 && value > 0;
                continue;
            }
            if (zeroPending) {
                out.append("零");
                zeroPending = false;
            }
            if (!(digit == 1 && pos == 1 && out.length() == 0)) {
                out.append(chineseDigit((char) ('0' + digit)));
            }
            out.append(units[pos]);
        }
        return out.toString();
    }

    private String chineseDigit(char c) {
        return switch (c) {
            case '0' -> "零";
            case '1' -> "一";
            case '2' -> "二";
            case '3' -> "三";
            case '4' -> "四";
            case '5' -> "五";
            case '6' -> "六";
            case '7' -> "七";
            case '8' -> "八";
            case '9' -> "九";
            default -> String.valueOf(c);
        };
    }
}
