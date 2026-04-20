package com.qtz.airporteast2.voice.service;

import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class VoiceQueryRoutingService {

    private static final List<String> SMALL_TALK_KEYWORDS = List.of(
            "\u4f60\u597d", "\u60a8\u597d", "\u55e8", "\u54c8\u55bd", "hello", "hi",
            "\u65e9\u4e0a\u597d", "\u4e0b\u5348\u597d", "\u665a\u4e0a\u597d",
            "\u5728\u5417", "\u5728\u4e0d\u5728", "\u5fd9\u5417",
            "\u804a\u5929", "\u95f2\u804a", "\u4f60\u662f\u8c01", "\u8bb2\u4e2a\u7b11\u8bdd"
    );
    private static final List<String> ASSISTANT_META_KEYWORDS = List.of(
            "\u4ecb\u7ecd\u4f60\u81ea\u5df1",
            "\u4f60\u662f\u8c01",
            "\u4f60\u80fd\u505a\u4ec0\u4e48",
            "\u4f60\u53ef\u4ee5\u505a\u4ec0\u4e48",
            "\u4f60\u4f1a\u4ec0\u4e48",
            "\u4f60\u662f\u505a\u4ec0\u4e48\u7684",
            "\u4f60\u80fd\u5e2e\u6211\u505a\u4ec0\u4e48",
            "\u4f60\u80fd\u5e2e\u4ec0\u4e48",
            "\u4f60\u662f\u4ec0\u4e48\u52a9\u624b",
            "\u81ea\u6211\u4ecb\u7ecd"
    );
    private static final List<String> DOC_KEYWORDS = List.of(
            "\u6587\u6863", "\u6587\u4ef6", "\u624b\u518c", "\u8bf4\u660e\u4e66",
            "\u6307\u5357", "\u89c4\u8303", "\u5236\u5ea6", "\u6d41\u7a0b",
            "\u65b9\u6848", "\u9644\u4ef6", "pdf", "\u6750\u6599",
            "\u7ae0\u8282", "\u6761\u6b3e", "\u9644\u5f55", "\u8868\u683c", "\u539f\u6587"
    );
    private static final List<String> DETAIL_KEYWORDS = List.of(
            "\u7b2c\u51e0\u7ae0", "\u7b2c\u51e0\u8282", "\u7b2c\u51e0\u6761", "\u7b2c\u51e0\u9875",
            "\u54ea\u4e00\u7ae0", "\u54ea\u4e00\u8282", "\u54ea\u4e00\u6761", "\u54ea\u4e00\u9875",
            "\u7ae0\u8282", "\u6761\u6b3e", "\u9875", "\u539f\u6587",
            "\u5199\u5230", "\u63d0\u5230", "\u89c4\u5b9a", "\u8bf4\u660e",
            "\u7ec6\u8282", "\u5177\u4f53", "\u5185\u5bb9", "\u54ea\u4e00\u6bb5",
            "\u9644\u5f55", "\u8868\u683c"
    );
    private static final Pattern DOC_POSITION_PATTERN = Pattern.compile(
            "\u7b2c\\s*[0-9\u4e00\u4e8c\u4e09\u56db\u4e94\u516d\u4e03\u516b\u4e5d\u5341\u767e\u96f6\u4e24]+\\s*[\u7ae0\u8282\u6761\u9875\u90e8\u5206\u6b3e\u9879\u6bb5]|\\b\\d+(?:\\.\\d+){1,3}\\b"
    );

    public RagRoute decideRoute(String userText, boolean preferFastDefault) {
        if (!StringUtils.hasText(userText)) {
            return preferFastDefault ? RagRoute.FAST : RagRoute.HIGH_PRECISION;
        }

        String normalized = normalize(userText);
        if (isDocumentDetailQuery(normalized)) {
            return RagRoute.HIGH_PRECISION;
        }
        if (isAssistantMetaQuery(normalized)) {
            return RagRoute.SKIP;
        }
        if (isSmallTalk(normalized)) {
            return RagRoute.SKIP;
        }
        return preferFastDefault ? RagRoute.FAST : RagRoute.HIGH_PRECISION;
    }

    private boolean isDocumentDetailQuery(String normalized) {
        int docHits = countKeywordHits(normalized, DOC_KEYWORDS);
        int detailHits = countKeywordHits(normalized, DETAIL_KEYWORDS);
        boolean hasDocPosition = DOC_POSITION_PATTERN.matcher(normalized).find();
        boolean hasAnchorVerb = normalized.contains("\u6839\u636e")
                || normalized.contains("\u67e5\u770b")
                || normalized.contains("\u53c2\u7167");
        return hasDocPosition || (docHits > 0 && detailHits > 0) || (docHits > 0 && hasAnchorVerb);
    }

    private boolean isSmallTalk(String normalized) {
        if (normalized.length() > 24) {
            return false;
        }
        return SMALL_TALK_KEYWORDS.stream().anyMatch(normalized::contains);
    }

    private boolean isAssistantMetaQuery(String normalized) {
        return ASSISTANT_META_KEYWORDS.stream().anyMatch(normalized::contains);
    }

    private int countKeywordHits(String normalized, List<String> keywords) {
        int hits = 0;
        for (String keyword : keywords) {
            if (normalized.contains(keyword)) {
                hits++;
            }
        }
        return hits;
    }

    private String normalize(String userText) {
        return userText.trim()
                .toLowerCase(Locale.ROOT)
                .replace('\uFF1F', '?')
                .replace('\uFF0C', ',')
                .replace('\u3002', '.')
                .replaceAll("\\s+", "");
    }

    public enum RagRoute {
        SKIP,
        FAST,
        HIGH_PRECISION
    }
}
