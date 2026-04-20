package com.qtz.airporteast2.voice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.model.HubControlPointResultRecord;
import com.qtz.airporteast2.data.model.PileConstructionLogRecord;
import com.qtz.airporteast2.data.service.ControlPointsConfigService;
import com.qtz.airporteast2.data.service.HubControlPointResultService;
import com.qtz.airporteast2.data.service.PileConstructionLogService;
import com.qtz.airporteast2.voice.service.model.StructuredQueryContext;
import com.qtz.airporteast2.voice.service.model.StructuredQueryResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class StructuredDataQueryService {

    private static final Logger log = LoggerFactory.getLogger(StructuredDataQueryService.class);

    public static final Duration DEFAULT_CONTEXT_TTL = Duration.ofMinutes(10);
    private static final int MAX_DIRECT_IDENTIFIERS = 5;
    private static final String DATA_TYPE_PILE = "pile";
    private static final String DATA_TYPE_POINT = "point";
    private static final String DATA_TYPE_CONFIG = "config";
    private static final String QUERY_TYPE_RECORD = "record";
    private static final String QUERY_TYPE_AGGREGATE = "aggregate";
    private static final String FIELD_STATUS = "status";
    private static final String FIELD_POURING = "pouring";
    private static final String FIELD_VOLUME = "volume";
    private static final String FIELD_DUTY = "duty";
    private static final String FIELD_SPECIAL = "special";
    private static final String FIELD_CONCRETE = "concrete";
    private static final String FIELD_ELEVATION = "elevation";
    private static final String FIELD_COORDINATE = "coordinate";
    private static final String FIELD_LENGTH_DEPTH = "length_depth";
    private static final String FIELD_PLAN = "plan";
    private static final String FIELD_ACTUAL = "actual";
    private static final String FIELD_REMARK = "remark";
    private static final String FIELD_SUMMARY = "summary";
    private static final String FIELD_SEPARATOR = ",";
    private static final String NUMBER_TOKEN = "[0-9零〇一二两三四五六七八九十百千\\s]{1,12}";
    private static final Pattern PILE_ALPHA_PREFIX_PATTERN = Pattern.compile("(?iu)(?<![A-Z0-9])([A-Z])\\s*(" + NUMBER_TOKEN + ")");
    private static final Pattern PILE_ALPHA_LABEL_PATTERN = Pattern.compile("(?iu)桩号?\\s*(?:([A-Z])\\s*)?(" + NUMBER_TOKEN + ")");
    private static final Set<String> SINGLE_LETTER_POINT_PREFIXES = Set.of("D", "B", "S", "F");

    private static final Pattern PILE_PREFIX_PATTERN = Pattern.compile("(?iu)(?:(?<![A-Z0-9])Z\\s*|桩号?\\s*)([0-9零〇一二两三四五六七八九十百千\\s]{1,12})");
    private static final Pattern POINT_PREFIX_PATTERN = Pattern.compile("(?iu)(?<![A-Z0-9])(SDCPI|SDBM|HZ|JM|D|B|S|F)\\s*([0-9零〇一二两三四五六七八九十百千\\s]{1,12})");
    private static final Pattern EXPLICIT_DATE_PATTERN = Pattern.compile("(20\\d{2})[-/.年](\\d{1,2})[-/.月](\\d{1,2})日?");

    private final PileConstructionLogService pileConstructionLogService;
    private final HubControlPointResultService hubControlPointResultService;
    private final ControlPointsConfigService controlPointsConfigService;
    private final boolean enabled;

    @Autowired
    public StructuredDataQueryService(ObjectProvider<PileConstructionLogService> pileConstructionLogService,
                                      ObjectProvider<HubControlPointResultService> hubControlPointResultService,
                                      ObjectProvider<ControlPointsConfigService> controlPointsConfigService) {
        this(pileConstructionLogService.getIfAvailable(),
                hubControlPointResultService.getIfAvailable(),
                controlPointsConfigService.getIfAvailable(),
                true);
    }

    StructuredDataQueryService(PileConstructionLogService pileConstructionLogService,
                               HubControlPointResultService hubControlPointResultService,
                               ControlPointsConfigService controlPointsConfigService) {
        this(pileConstructionLogService, hubControlPointResultService, controlPointsConfigService, true);
    }

    private StructuredDataQueryService(PileConstructionLogService pileConstructionLogService,
                                       HubControlPointResultService hubControlPointResultService,
                                       ControlPointsConfigService controlPointsConfigService,
                                       boolean enabled) {
        this.pileConstructionLogService = pileConstructionLogService;
        this.hubControlPointResultService = hubControlPointResultService;
        this.controlPointsConfigService = controlPointsConfigService;
        this.enabled = enabled;
    }

    public static StructuredDataQueryService disabled() {
        return new StructuredDataQueryService(null, null, null, false);
    }

    public StructuredQueryResult query(String userText, StructuredQueryContext previousContext) {
        if (!enabled || !StringUtils.hasText(userText)) {
            return StructuredQueryResult.noMatch();
        }

        try {
            QueryParts parts = parse(userText, previousContext);
            if (parts.documentIntent) {
                return StructuredQueryResult.noMatch();
            }
            if (parts.aggregateIntent != null) {
                return queryPileAggregate(parts);
            }
            if (!parts.pileNumbers.isEmpty()) {
                return queryPiles(parts);
            }
            if (!parts.pointCodes.isEmpty()) {
                return queryPoints(parts);
            }
            if (parts.usesContext && DATA_TYPE_PILE.equals(parts.dataType)) {
                return queryPiles(parts);
            }
            if (parts.usesContext && DATA_TYPE_POINT.equals(parts.dataType)) {
                return queryPoints(parts);
            }
            if (parts.configTarget != null) {
                return queryControlPointConfig(parts);
            }
            return StructuredQueryResult.noMatch();
        } catch (Exception ex) {
            log.warn("Structured data query fallback. error={}", ex.getMessage());
            return StructuredQueryResult.fallback("exception");
        }
    }

    private QueryParts parse(String userText, StructuredQueryContext previousContext) {
        String normalized = normalize(userText);
        List<String> pileNumbers = extractPileNumbers(normalized);
        List<String> pointCodes = extractPointCodes(normalized);
        String fieldIntent = resolveFieldIntent(normalized);
        String aggregateIntent = resolveAggregateIntent(normalized);
        boolean documentIntent = isDocumentIntent(normalized, pileNumbers, pointCodes, aggregateIntent, fieldIntent);

        boolean usesContext = false;
        String dataType = !pileNumbers.isEmpty() ? DATA_TYPE_PILE : (!pointCodes.isEmpty() ? DATA_TYPE_POINT : "");
        if (!documentIntent && pileNumbers.isEmpty() && pointCodes.isEmpty() && aggregateIntent == null
                && hasUsableContext(previousContext) && hasFollowUpIntent(normalized, fieldIntent)) {
            usesContext = true;
            dataType = previousContext.dataType();
            fieldIntent = FIELD_SUMMARY.equals(fieldIntent) && StringUtils.hasText(previousContext.fieldIntent())
                    ? previousContext.fieldIntent()
                    : fieldIntent;
            if (DATA_TYPE_PILE.equals(dataType)) {
                pileNumbers = previousContext.identifiers();
            } else if (DATA_TYPE_POINT.equals(dataType)) {
                pointCodes = previousContext.identifiers();
            }
        }

        String configTarget = null;
        if (pointCodes.isEmpty() && pileNumbers.isEmpty() && normalized.contains("控制点")) {
            configTarget = normalized;
            dataType = DATA_TYPE_CONFIG;
        }

        return new QueryParts(normalized, pileNumbers, pointCodes, fieldIntent, aggregateIntent, documentIntent, usesContext, dataType, configTarget);
    }

    private List<String> extractPileNumbers(String normalized) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher matcher = PILE_ALPHA_PREFIX_PATTERN.matcher(normalized);
        while (matcher.find()) {
            String prefix = safe(matcher.group(1), "").toUpperCase(Locale.ROOT);
            if (SINGLE_LETTER_POINT_PREFIXES.contains(prefix)) {
                continue;
            }
            String digits = normalizeNumberToken(matcher.group(2));
            if (StringUtils.hasText(digits)) {
                out.add(prefix + digits);
            }
        }
        Matcher labelMatcher = PILE_ALPHA_LABEL_PATTERN.matcher(normalized);
        while (labelMatcher.find()) {
            String prefix = safe(labelMatcher.group(1), "Z").toUpperCase(Locale.ROOT);
            String digits = normalizeNumberToken(labelMatcher.group(2));
            if (StringUtils.hasText(digits)) {
                out.add(prefix + digits);
            }
        }
        return List.copyOf(out);
    }

    private List<String> extractPointCodes(String normalized) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        Matcher matcher = POINT_PREFIX_PATTERN.matcher(normalized);
        while (matcher.find()) {
            String prefix = matcher.group(1).toUpperCase(Locale.ROOT);
            String digits = normalizeNumberToken(matcher.group(2));
            if (StringUtils.hasText(digits)) {
                out.add(prefix + digits);
            }
        }
        return List.copyOf(out);
    }

    private String resolveAggregateIntent(String normalized) {
        if (normalized.contains("谁值班最多") || normalized.contains("值班最多")) {
            return "duty_top";
        }
        if (!normalized.contains("桩")) {
            return null;
        }
        if ((normalized.contains("负责") || normalized.contains("值班")) && (normalized.contains("多少") || normalized.contains("几"))) {
            return "duty_person_count";
        }
        if (normalized.contains("浇筑了哪些") || normalized.contains("浇筑哪些")) {
            return "pouring_date";
        }
        if (normalized.contains("多少") || normalized.contains("几") || normalized.contains("统计") || normalized.contains("总共")) {
            return "status_count";
        }
        return null;
    }

    private String resolveFieldIntent(String normalized) {
        List<String> intents = new ArrayList<>();
        if (normalized.contains("坐标") || normalized.contains("位置") || normalized.contains("COORDINATE")) {
            intents.add(FIELD_COORDINATE);
        }
        if (normalized.contains("方量") || normalized.contains("报料")) {
            intents.add(FIELD_VOLUME);
        }
        if (normalized.contains("浇筑")) {
            intents.add(FIELD_POURING);
        }
        if (normalized.contains("状态") || normalized.contains("进度") || normalized.contains("怎么样")) {
            intents.add(FIELD_STATUS);
        }
        if (normalized.contains("值班") || normalized.contains("责任人") || normalized.contains("负责人")) {
            intents.add(FIELD_DUTY);
        }
        if (normalized.contains("特殊") || normalized.contains("异常")) {
            intents.add(FIELD_SPECIAL);
        }
        if (normalized.contains("混凝土") || normalized.contains("标号") || normalized.contains("等级")) {
            intents.add(FIELD_CONCRETE);
        }
        if (normalized.contains("标高") || normalized.contains("高程")) {
            intents.add(FIELD_ELEVATION);
        }
        if (normalized.contains("桩长") || normalized.contains("孔深") || normalized.contains("深度")) {
            intents.add(FIELD_LENGTH_DEPTH);
        }
        if (normalized.contains("计划")) {
            intents.add(FIELD_PLAN);
        }
        if (normalized.contains("实际")) {
            intents.add(FIELD_ACTUAL);
        }
        if (normalized.contains("备注")) {
            intents.add(FIELD_REMARK);
        }
        return intents.isEmpty() ? FIELD_SUMMARY : String.join(FIELD_SEPARATOR, intents);
    }

    private StructuredQueryResult queryPiles(QueryParts parts) {
        if (pileConstructionLogService == null) {
            return StructuredQueryResult.fallback("pile_service_unavailable");
        }
        if (parts.pileNumbers.size() > MAX_DIRECT_IDENTIFIERS) {
            return tooManyIdentifiers(DATA_TYPE_PILE, parts.pileNumbers);
        }

        List<PileConstructionLogRecord> records = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String pileNumber : parts.pileNumbers) {
            try {
                PileConstructionLogRecord record = pileConstructionLogService.findByPileNumber(pileNumber);
                if (record == null) {
                    missing.add(pileNumber);
                } else {
                    records.add(record);
                }
            } catch (DataModuleException ex) {
                if (ex.getStatus() == HttpStatus.NOT_FOUND) {
                    missing.add(pileNumber);
                } else {
                    throw ex;
                }
            }
        }

        if (records.isEmpty()) {
            String answer = "未查到桩号 " + String.join("、", parts.pileNumbers) + " 的施工记录。";
            return notFound(DATA_TYPE_PILE, QUERY_TYPE_RECORD, parts.pileNumbers, answer, "pile_not_found");
        }

        String answer = records.stream()
                .map(record -> formatPile(record, parts.fieldIntent))
                .collect(Collectors.joining("\n"));
        if (!missing.isEmpty()) {
            answer += "\n未查到：" + String.join("、", missing) + "。";
        }

        List<String> identifiers = records.stream()
                .map(PileConstructionLogRecord::getPileNumber)
                .filter(StringUtils::hasText)
                .toList();
        return hit(DATA_TYPE_PILE, QUERY_TYPE_RECORD, identifiers, answer, referencesByDataType(DATA_TYPE_PILE),
                new StructuredQueryContext(DATA_TYPE_PILE, identifiers, parts.fieldIntent, System.currentTimeMillis()));
    }

    private StructuredQueryResult queryPoints(QueryParts parts) {
        if (hubControlPointResultService == null) {
            return StructuredQueryResult.fallback("point_service_unavailable");
        }
        if (parts.pointCodes.size() > MAX_DIRECT_IDENTIFIERS) {
            return tooManyIdentifiers(DATA_TYPE_POINT, parts.pointCodes);
        }

        List<HubControlPointResultRecord> records = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        for (String pointCode : parts.pointCodes) {
            HubControlPointResultRecord record = findPoint(pointCode);
            if (record == null) {
                missing.add(pointCode);
            } else {
                records.add(record);
            }
        }

        if (records.isEmpty()) {
            StructuredQueryResult configResult = queryControlPointConfig(parts);
            if (configResult.status() == StructuredQueryResult.Status.HIT) {
                return configResult;
            }
            String answer = "未查到控制点编号 " + String.join("、", parts.pointCodes) + " 的成果记录。";
            return notFound(DATA_TYPE_POINT, QUERY_TYPE_RECORD, parts.pointCodes, answer, "point_not_found");
        }

        String answer = records.stream()
                .map(record -> formatPoint(record, parts.fieldIntent))
                .collect(Collectors.joining("\n"));
        if (!missing.isEmpty()) {
            answer += "\n未查到：" + String.join("、", missing) + "。";
        }

        List<String> identifiers = records.stream()
                .map(HubControlPointResultRecord::getPointCode)
                .filter(StringUtils::hasText)
                .toList();
        return hit(DATA_TYPE_POINT, QUERY_TYPE_RECORD, identifiers, answer, referencesByDataType(DATA_TYPE_POINT),
                new StructuredQueryContext(DATA_TYPE_POINT, identifiers, parts.fieldIntent, System.currentTimeMillis()));
    }

    private HubControlPointResultRecord findPoint(String pointCode) {
        for (String candidate : pointLookupCandidates(pointCode)) {
            try {
                HubControlPointResultRecord record = hubControlPointResultService.findByPointCode(candidate);
                if (record != null) {
                    return record;
                }
            } catch (DataModuleException ex) {
                if (ex.getStatus() != HttpStatus.NOT_FOUND) {
                    throw ex;
                }
            }
        }
        return null;
    }

    private List<String> pointLookupCandidates(String pointCode) {
        if (!StringUtils.hasText(pointCode)) {
            return List.of();
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        out.add(pointCode);
        Matcher matcher = Pattern.compile("(?i)^(SDCPI|SDBM)(\\d)$").matcher(pointCode);
        if (matcher.matches()) {
            out.add(matcher.group(1).toUpperCase(Locale.ROOT) + "0" + matcher.group(2));
        }
        return List.copyOf(out);
    }

    private StructuredQueryResult queryPileAggregate(QueryParts parts) {
        if (pileConstructionLogService == null) {
            return StructuredQueryResult.fallback("pile_service_unavailable");
        }
        List<PileConstructionLogRecord> records = pileConstructionLogService.findAll();
        if (records == null || records.isEmpty()) {
            return notFound(DATA_TYPE_PILE, QUERY_TYPE_AGGREGATE, List.of(), "未查到桩基施工记录。", "pile_empty");
        }

        String answer;
        if ("duty_top".equals(parts.aggregateIntent)) {
            answer = aggregateDutyTop(records);
        } else if ("duty_person_count".equals(parts.aggregateIntent)) {
            answer = aggregateDutyPerson(records, parts.normalized);
        } else if ("pouring_date".equals(parts.aggregateIntent)) {
            answer = aggregatePouringDate(records, parts.normalized);
        } else {
            answer = aggregateStatus(records, parts.normalized);
        }

        return hit(DATA_TYPE_PILE, QUERY_TYPE_AGGREGATE, List.of(), answer, referencesByDataType(DATA_TYPE_PILE), null);
    }

    private String aggregateStatus(List<PileConstructionLogRecord> records, String normalized) {
        Map<String, Long> counts = records.stream()
                .collect(Collectors.groupingBy(record -> safe(record.getStatus(), "未填写"), LinkedHashMap::new, Collectors.counting()));
        long total = records.size();
        if (normalized.contains("已完成")) {
            return "已完成桩基 " + counts.getOrDefault("已完成", 0L) + " 根，总计 " + total + " 根。";
        }
        if (normalized.contains("施工中")) {
            return "施工中桩基 " + counts.getOrDefault("施工中", 0L) + " 根，总计 " + total + " 根。";
        }
        if (normalized.contains("未开始")) {
            return "未开始桩基 " + counts.getOrDefault("未开始", 0L) + " 根，总计 " + total + " 根。";
        }
        return "桩基总计 " + total + " 根；已完成 " + counts.getOrDefault("已完成", 0L)
                + " 根，施工中 " + counts.getOrDefault("施工中", 0L)
                + " 根，未开始 " + counts.getOrDefault("未开始", 0L) + " 根。";
    }

    private String aggregateDutyTop(List<PileConstructionLogRecord> records) {
        Map<String, Long> counts = records.stream()
                .map(PileConstructionLogRecord::getDutyPerson)
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.groupingBy(person -> person, Collectors.counting()));
        if (counts.isEmpty()) {
            return "当前桩基施工记录里没有值班人员信息。";
        }
        String top = counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()).thenComparing(Map.Entry.comparingByKey()))
                .limit(3)
                .map(entry -> entry.getKey() + " " + entry.getValue() + " 根")
                .collect(Collectors.joining("，"));
        return "值班记录最多的前 3 位是：" + top + "。";
    }

    private String aggregateDutyPerson(List<PileConstructionLogRecord> records, String normalized) {
        Set<String> people = records.stream()
                .map(PileConstructionLogRecord::getDutyPerson)
                .filter(StringUtils::hasText)
                .map(String::trim)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        for (String person : people) {
            if (normalized.contains(person)) {
                long count = records.stream().filter(record -> person.equals(safe(record.getDutyPerson(), "").trim())).count();
                return person + " 负责或值班的桩基记录有 " + count + " 根。";
            }
        }
        return "请说明要查询哪位值班人员，例如“张三负责多少根桩”。";
    }

    private String aggregatePouringDate(List<PileConstructionLogRecord> records, String normalized) {
        LocalDate date = extractExplicitDate(normalized);
        if (date == null) {
            return "请说明具体浇筑日期，例如“2026年3月7日浇筑了哪些桩”。";
        }
        List<String> pileNumbers = records.stream()
                .filter(record -> date.equals(record.getPouringDate()))
                .map(PileConstructionLogRecord::getPileNumber)
                .filter(StringUtils::hasText)
                .toList();
        if (pileNumbers.isEmpty()) {
            return date + " 没有查到浇筑记录。";
        }
        return date + " 浇筑了 " + pileNumbers.size() + " 根桩：" + String.join("、", pileNumbers) + "。";
    }

    private StructuredQueryResult queryControlPointConfig(QueryParts parts) {
        if (controlPointsConfigService == null) {
            return StructuredQueryResult.fallback("config_service_unavailable");
        }
        JsonNode root = controlPointsConfigService.findCurrentConfig();
        if (root == null || root.isMissingNode() || root.isNull()) {
            return StructuredQueryResult.noMatch();
        }

        List<ConfigMatch> matches = findConfigMatches(root, parts);
        if (matches.isEmpty()) {
            return StructuredQueryResult.noMatch();
        }

        ConfigMatch best = matches.get(0);
        String answer = "控制点配置中匹配到：" + best.path() + formatConfigDetails(best.node()) + "。";
        String identifier = StringUtils.hasText(best.identifier()) ? best.identifier() : best.path();
        return hit(DATA_TYPE_CONFIG, QUERY_TYPE_RECORD, List.of(identifier), answer, referencesByDataType(DATA_TYPE_CONFIG),
                new StructuredQueryContext(DATA_TYPE_CONFIG, List.of(identifier), FIELD_SUMMARY, System.currentTimeMillis()));
    }

    private List<ConfigMatch> findConfigMatches(JsonNode root, QueryParts parts) {
        String target = parts.pointCodes.isEmpty() ? parts.normalized : parts.pointCodes.get(0);
        if (!StringUtils.hasText(target)) {
            return List.of();
        }

        String normalizedTarget = normalize(target).replaceAll("\\s+", "");
        List<ConfigMatch> matches = new ArrayList<>();
        ArrayDeque<ConfigVisit> stack = new ArrayDeque<>();
        stack.push(new ConfigVisit(root, ""));
        while (!stack.isEmpty()) {
            ConfigVisit visit = stack.pop();
            JsonNode node = visit.node();
            if (node == null || node.isNull()) {
                continue;
            }
            String title = firstText(node, "title", "name");
            String path = joinPath(visit.path(), title);
            String haystack = normalize(String.join(" ",
                    safe(title, ""),
                    firstText(node, "ref", "xbsjGuid"),
                    firstNestedText(node, "czmObject", "name"))).replaceAll("\\s+", "");
            if (StringUtils.hasText(haystack) && (haystack.contains(normalizedTarget) || normalizedTarget.contains(haystack))) {
                matches.add(new ConfigMatch(node, StringUtils.hasText(path) ? path : haystack, firstText(node, "ref", "xbsjGuid", "name", "title")));
            }
            JsonNode children = node.get("children");
            if (children != null && children.isArray()) {
                for (int i = children.size() - 1; i >= 0; i--) {
                    stack.push(new ConfigVisit(children.get(i), path));
                }
            }
        }
        return matches;
    }

    private String formatConfigDetails(JsonNode node) {
        List<String> details = new ArrayList<>();
        addIfPresent(details, "名称", firstNestedText(node, "czmObject", "name"));
        addIfPresent(details, "引用", firstText(node, "ref"));
        addIfPresent(details, "GUID", firstText(node, "xbsjGuid"));
        return details.isEmpty() ? "" : "，" + String.join("，", details);
    }

    private String formatPile(PileConstructionLogRecord record, String fieldIntent) {
        List<String> fields = new ArrayList<>();
        String pileNumber = safe(record.getPileNumber(), "该桩");
        if (isMultiFieldIntent(fieldIntent)) {
            for (String singleIntent : splitFieldIntents(fieldIntent)) {
                appendPileFields(fields, record, singleIntent);
            }
        } else {
            appendPileFields(fields, record, fieldIntent);
        }
        return pileNumber + "：" + (fields.isEmpty() ? "该字段暂无数据。" : String.join("，", fields) + "。");
    }

    private void appendPileFields(List<String> fields, PileConstructionLogRecord record, String fieldIntent) {
        switch (safe(fieldIntent, FIELD_SUMMARY)) {
            case FIELD_POURING -> {
                addIfPresent(fields, "浇筑日期", format(record.getPouringDate()));
                addIfPresent(fields, "开始时间", format(record.getStartTime()));
                addIfPresent(fields, "结束时间", format(record.getEndTime()));
                addIfPresent(fields, "实际浇筑方量", format(record.getActualPouredVolume()));
                addIfPresent(fields, "报料方量", format(record.getReportedVolume()));
            }
            case FIELD_VOLUME -> {
                addIfPresent(fields, "设计方量", format(record.getDesignedVolume()));
                addIfPresent(fields, "报料方量", format(record.getReportedVolume()));
                addIfPresent(fields, "实际浇筑方量", format(record.getActualPouredVolume()));
            }
            case FIELD_DUTY -> addIfPresent(fields, "值班人员", record.getDutyPerson());
            case FIELD_SPECIAL -> {
                addIfPresent(fields, "特殊情况", record.getSpecialSituation());
                addIfPresent(fields, "备注", record.getRemarks());
            }
            case FIELD_CONCRETE -> addIfPresent(fields, "混凝土等级", record.getConcreteGrade());
            case FIELD_ELEVATION -> {
                addIfPresent(fields, "设计桩顶标高", format(record.getDesignedPileTopElevation()));
                addIfPresent(fields, "设计桩底标高", format(record.getDesignedPileBottomElevation()));
                addIfPresent(fields, "实际桩顶标高", format(record.getActualPileTopElevation()));
                addIfPresent(fields, "原地面标高", format(record.getOriginalGroundElevation()));
                addIfPresent(fields, "护筒顶标高", format(record.getCasingTopElevation()));
            }
            case FIELD_LENGTH_DEPTH -> {
                addIfPresent(fields, "设计桩长", format(record.getDesignedPileLength()));
                addIfPresent(fields, "孔深", format(record.getHoleDepth()));
                addIfPresent(fields, "实测孔深", format(record.getActualHoleDepth()));
            }
            case FIELD_PLAN -> {
                addIfPresent(fields, "计划开始", format(record.getPlannedStartDate()));
                addIfPresent(fields, "计划完成", format(record.getPlannedEndDate()));
            }
            case FIELD_ACTUAL -> {
                addIfPresent(fields, "实际开始", format(record.getActualStartDate()));
                addIfPresent(fields, "实际结束", format(record.getActualEndDate()));
            }
            case FIELD_REMARK -> {
                addIfPresent(fields, "备注", record.getRemarks());
                addIfPresent(fields, "特殊情况", record.getSpecialSituation());
            }
            default -> {
                addIfPresent(fields, "状态", record.getStatus());
                addIfPresent(fields, "计划", dateRange(record.getPlannedStartDate(), record.getPlannedEndDate()));
                addIfPresent(fields, "实际", dateRange(record.getActualStartDate(), record.getActualEndDate()));
                addIfPresent(fields, "浇筑日期", format(record.getPouringDate()));
                addIfPresent(fields, "值班人员", record.getDutyPerson());
                addIfPresent(fields, "特殊情况", record.getSpecialSituation());
            }
        }
    }

    private String formatPoint(HubControlPointResultRecord record, String fieldIntent) {
        List<String> fields = new ArrayList<>();
        String pointCode = safe(record.getPointCode(), "该控制点");
        if (hasFieldIntent(fieldIntent, FIELD_COORDINATE) || FIELD_SUMMARY.equals(fieldIntent)) {
            addIfPresent(fields, "X", format(record.getCoordinateX()));
            addIfPresent(fields, "Y", format(record.getCoordinateY()));
        }
        if (hasFieldIntent(fieldIntent, FIELD_ELEVATION) || FIELD_SUMMARY.equals(fieldIntent)) {
            addIfPresent(fields, "高程", format(record.getElevation()));
        }
        if (hasFieldIntent(fieldIntent, FIELD_REMARK) || FIELD_SUMMARY.equals(fieldIntent)) {
            addIfPresent(fields, "备注", record.getRemark());
        }
        return pointCode + "：" + (fields.isEmpty() ? "该字段暂无数据。" : String.join("，", fields) + "。");
    }

    private StructuredQueryResult hit(String dataType, String queryType, List<String> identifiers, String answer,
                                      List<String> references, StructuredQueryContext nextContext) {
        return new StructuredQueryResult(StructuredQueryResult.Status.HIT, answer, answer, dataType, queryType,
                identifiers, references, "", nextContext);
    }

    private StructuredQueryResult notFound(String dataType, String queryType, List<String> identifiers, String answer, String reason) {
        return new StructuredQueryResult(StructuredQueryResult.Status.NOT_FOUND, answer, answer, dataType, queryType,
                identifiers, referencesByDataType(dataType), reason, null);
    }

    private StructuredQueryResult tooManyIdentifiers(String dataType, List<String> identifiers) {
        String label = DATA_TYPE_PILE.equals(dataType) ? "桩号" : "控制点编号";
        String answer = "一次识别到 " + identifiers.size() + " 个" + label + "，请把范围缩小到 " + MAX_DIRECT_IDENTIFIERS + " 个以内。";
        return new StructuredQueryResult(StructuredQueryResult.Status.HIT, answer, answer, dataType, QUERY_TYPE_RECORD,
                identifiers, referencesByDataType(dataType), "too_many_identifiers", null);
    }

    private List<String> referencesByDataType(String dataType) {
        return switch (dataType) {
            case DATA_TYPE_PILE -> List.of("来源：桩基施工记录表 pile_construction_log");
            case DATA_TYPE_POINT -> List.of("来源：控制点成果表 hub_control_point_result");
            case DATA_TYPE_CONFIG -> List.of("来源：控制点配置表 control_points_config");
            default -> List.of();
        };
    }

    private boolean hasUsableContext(StructuredQueryContext context) {
        return context != null
                && StringUtils.hasText(context.dataType())
                && context.identifiers() != null
                && !context.identifiers().isEmpty()
                && System.currentTimeMillis() - context.updatedAtMs() <= DEFAULT_CONTEXT_TTL.toMillis();
    }

    private boolean hasFollowUpIntent(String normalized, String fieldIntent) {
        if (!FIELD_SUMMARY.equals(fieldIntent)) {
            return true;
        }
        return normalized.contains("那") || normalized.contains("这个") || normalized.contains("它")
                || normalized.contains("呢") || normalized.length() <= 8;
    }

    private boolean isDocumentIntent(String normalized, List<String> pileNumbers, List<String> pointCodes,
                                     String aggregateIntent, String fieldIntent) {
        if (!pileNumbers.isEmpty() || !pointCodes.isEmpty() || aggregateIntent != null || !FIELD_SUMMARY.equals(fieldIntent)) {
            return false;
        }
        return normalized.contains("规范") || normalized.contains("流程") || normalized.contains("工艺")
                || normalized.contains("方案") || normalized.contains("标准") || normalized.contains("验收")
                || normalized.contains("注意事项") || normalized.contains("怎么施工");
    }

    private boolean hasFieldIntent(String fieldIntent, String expected) {
        for (String intent : splitFieldIntents(fieldIntent)) {
            if (expected.equals(intent)) {
                return true;
            }
        }
        return false;
    }

    private boolean isMultiFieldIntent(String fieldIntent) {
        return StringUtils.hasText(fieldIntent) && fieldIntent.contains(FIELD_SEPARATOR);
    }

    private List<String> splitFieldIntents(String fieldIntent) {
        if (!StringUtils.hasText(fieldIntent)) {
            return List.of(FIELD_SUMMARY);
        }
        return List.of(fieldIntent.split(FIELD_SEPARATOR)).stream()
                .map(String::trim)
                .filter(StringUtils::hasText)
                .toList();
    }

    private String normalize(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == 12288) {
                out.append(' ');
            } else if (c >= 65281 && c <= 65374) {
                out.append((char) (c - 65248));
            } else {
                out.append(c);
            }
        }
        return out.toString().toUpperCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private String normalizeNumberToken(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        String token = raw.replaceAll("\\s+", "");
        if (token.matches("\\d+")) {
            return token;
        }
        if (token.contains("十") || token.contains("百") || token.contains("千")) {
            Integer parsed = parseChineseNumber(token);
            if (parsed != null) {
                return String.valueOf(parsed);
            }
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            if (Character.isDigit(c)) {
                out.append(c);
                continue;
            }
            Integer digit = chineseDigit(c);
            if (digit != null) {
                out.append(digit);
            }
        }
        return out.toString();
    }

    private Integer parseChineseNumber(String token) {
        int result = 0;
        int current = 0;
        boolean seenUnit = false;
        for (int i = 0; i < token.length(); i++) {
            char c = token.charAt(i);
            Integer digit = chineseDigit(c);
            if (digit != null) {
                current = digit;
                continue;
            }
            int unit = switch (c) {
                case '十' -> 10;
                case '百' -> 100;
                case '千' -> 1000;
                default -> 0;
            };
            if (unit > 0) {
                seenUnit = true;
                result += (current == 0 ? 1 : current) * unit;
                current = 0;
            }
        }
        result += current;
        return seenUnit && result > 0 ? result : null;
    }

    private Integer chineseDigit(char c) {
        return switch (c) {
            case '零', '〇' -> 0;
            case '一' -> 1;
            case '二', '两' -> 2;
            case '三' -> 3;
            case '四' -> 4;
            case '五' -> 5;
            case '六' -> 6;
            case '七' -> 7;
            case '八' -> 8;
            case '九' -> 9;
            default -> null;
        };
    }

    private LocalDate extractExplicitDate(String normalized) {
        Matcher matcher = EXPLICIT_DATE_PATTERN.matcher(normalized);
        if (!matcher.find()) {
            return null;
        }
        return LocalDate.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), Integer.parseInt(matcher.group(3)));
    }

    private void addIfPresent(List<String> fields, String label, String value) {
        if (StringUtils.hasText(value)) {
            fields.add(label + "：" + value.trim());
        }
    }

    private String dateRange(LocalDate start, LocalDate end) {
        if (start == null && end == null) {
            return "";
        }
        return format(start) + " 至 " + format(end);
    }

    private String format(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    private String format(LocalTime value) {
        return value == null ? "" : value.toString();
    }

    private String format(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    private String safe(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }

    private String firstText(JsonNode node, String... fields) {
        if (node == null || fields == null) {
            return "";
        }
        for (String field : fields) {
            JsonNode child = node.get(field);
            if (child != null && child.isValueNode() && StringUtils.hasText(child.asText())) {
                return child.asText();
            }
        }
        return "";
    }

    private String firstNestedText(JsonNode node, String parent, String field) {
        JsonNode child = node == null ? null : node.get(parent);
        return firstText(child, field);
    }

    private String joinPath(String parent, String title) {
        if (!StringUtils.hasText(title)) {
            return safe(parent, "");
        }
        return StringUtils.hasText(parent) ? parent + " > " + title : title;
    }

    private record QueryParts(String normalized,
                              List<String> pileNumbers,
                              List<String> pointCodes,
                              String fieldIntent,
                              String aggregateIntent,
                              boolean documentIntent,
                              boolean usesContext,
                              String dataType,
                              String configTarget) {
    }

    private record ConfigVisit(JsonNode node, String path) {
    }

    private record ConfigMatch(JsonNode node, String path, String identifier) {
    }
}
