package com.qtz.airporteast2.data.controller;

import com.qtz.airporteast2.data.exception.DataModuleException;
import com.qtz.airporteast2.data.model.Result;
import com.qtz.airporteast2.data.model.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.ibatis.exceptions.PersistenceException;
import org.mybatis.spring.MyBatisSystemException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@RestControllerAdvice(basePackages = "com.qtz.airporteast2.data")
@ConditionalOnProperty(name = "data.module.enabled", havingValue = "true")
public class DataModuleExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(DataModuleExceptionHandler.class);

    private static final String DEFAULT_BAD_REQUEST_MESSAGE = "请检查请求参数后重试";
    private static final String DEFAULT_UNAVAILABLE_MESSAGE = "数据模块暂时不可用，请稍后重试";
    private static final String DEFAULT_INTERNAL_MESSAGE = "数据模块处理失败，请稍后重试";
    private static final String REQUEST_ID_HINT = "如果问题持续，请将 requestId 提供给管理员协助排查";

    @ExceptionHandler(DataModuleException.class)
    public ResponseEntity<Result<Void>> handleDataModuleException(DataModuleException ex, HttpServletRequest request) {
        return build(ex.getStatus(), ex.getMessage(), ex.getDetails(), ex.getSuggestion(), request, ex);
    }

    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<Void>> handleMissingRequestPart(MissingServletRequestPartException ex, HttpServletRequest request) {
        return build(
                HttpStatus.BAD_REQUEST,
                "未检测到上传文件，请先选择 Excel 文件",
                List.of("请确认上传字段名为 file"),
                "重新选择 .xls 或 .xlsx 文件后再试",
                request,
                ex
        );
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<Void>> handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        return build(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "上传文件过大，请控制在 32MB 以内",
                List.of("当前系统上传限制为 32MB"),
                "请删除 Excel 冗余内容或拆分后再试",
                request,
                ex
        );
    }

    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<Result<Void>> handleMultipart(MultipartException ex, HttpServletRequest request) {
        Throwable root = rootCauseOf(ex);
        if (root instanceof MaxUploadSizeExceededException maxUploadSizeExceededException) {
            return handleMaxUploadSize(maxUploadSizeExceededException, request);
        }
        return build(
                HttpStatus.BAD_REQUEST,
                "上传请求解析失败，请重新选择文件后重试",
                List.of("请确认浏览器上传的是完整的 Excel 文件"),
                "如仍失败，请刷新页面后重试",
                request,
                ex
        );
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<Void>> handleMediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
        return build(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                "不支持当前上传类型，请使用 Excel 文件导入",
                List.of("仅支持 multipart/form-data 请求"),
                "请重新选择 .xls 或 .xlsx 文件",
                request,
                ex
        );
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Result<Void>> handleRequestArgument(Exception ex, HttpServletRequest request) {
        return build(
                HttpStatus.BAD_REQUEST,
                DEFAULT_BAD_REQUEST_MESSAGE,
                List.of("请检查请求参数是否完整且格式正确"),
                "修正参数后重新请求",
                request,
                ex
        );
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Result<Void>> handleBadRequest(IllegalArgumentException ex, HttpServletRequest request) {
        return build(
                HttpStatus.BAD_REQUEST,
                safeMessage(ex.getMessage(), DEFAULT_BAD_REQUEST_MESSAGE),
                List.of(),
                "请根据提示修正后重试",
                request,
                ex
        );
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Result<Void>> handleIllegalState(IllegalStateException ex, HttpServletRequest request) {
        return build(
                HttpStatus.SERVICE_UNAVAILABLE,
                "数据模块暂时不可用，请先确认数据源配置",
                List.of("请确认 data.module.datasource.url、username 和 password 配置正确"),
                "数据源修复后重启后端服务",
                request,
                ex
        );
    }

    @ExceptionHandler({DataAccessException.class, MyBatisSystemException.class, PersistenceException.class, SQLException.class})
    public ResponseEntity<Result<Void>> handleDatabaseException(Exception ex, HttpServletRequest request) {
        DataModuleException mapped = mapDatabaseException(ex);
        return build(mapped.getStatus(), mapped.getMessage(), mapped.getDetails(), mapped.getSuggestion(), request, ex);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<Void>> handleOther(Exception ex, HttpServletRequest request) {
        return build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                DEFAULT_INTERNAL_MESSAGE,
                List.of(REQUEST_ID_HINT),
                "请稍后重试，如多次失败请联系管理员",
                request,
                ex
        );
    }

    private ResponseEntity<Result<Void>> build(
            HttpStatus httpStatus,
            String message,
            List<String> details,
            String suggestion,
            HttpServletRequest request,
            Exception ex
    ) {
        String requestId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String path = request == null ? "" : request.getRequestURI();

        Result<Void> body = Result.error(
                toResultCode(httpStatus),
                safeMessage(message, defaultMessageFor(httpStatus)),
                details == null ? List.of() : List.copyOf(details),
                suggestion
        );

        log(httpStatus, requestId, path, ex, body);
        return ResponseEntity.status(httpStatus).body(body);
    }

    private ResultCode toResultCode(HttpStatus httpStatus) {
        return switch (httpStatus.value()) {
            case 400 -> ResultCode.BAD_REQUEST;
            case 401 -> ResultCode.UNAUTHORIZED;
            case 403 -> ResultCode.FORBIDDEN;
            case 404 -> ResultCode.NOT_FOUND;
            case 409 -> ResultCode.CONFLICT;
            case 413 -> ResultCode.PAYLOAD_TOO_LARGE;
            case 415 -> ResultCode.UNSUPPORTED_MEDIA_TYPE;
            case 500 -> ResultCode.INTERNAL_ERROR;
            case 503 -> ResultCode.SERVICE_UNAVAILABLE;
            default -> ResultCode.INTERNAL_ERROR;
        };
    }

    private void log(HttpStatus status, String requestId, String path, Exception ex, Result<Void> body) {
        if (status.is5xxServerError()) {
            log.error("[data-module] requestId={} path={} code={} message={}", requestId, path, body.getCode(), body.getMessage(), ex);
        } else {
            log.warn(
                    "[data-module] requestId={} path={} code={} message={} details={} cause={}",
                    requestId,
                    path,
                    body.getCode(),
                    body.getMessage(),
                    body.getDetails(),
                    summarize(ex)
            );
        }
    }

    private String summarize(Exception ex) {
        if (ex == null) {
            return "";
        }

        Throwable root = rootCauseOf(ex);
        String rootMessage = messageOf(root);
        String typeName = root == null ? ex.getClass().getSimpleName() : root.getClass().getSimpleName();
        if (rootMessage.isBlank()) {
            return typeName;
        }
        return typeName + ": " + rootMessage;
    }

    private DataModuleException mapDatabaseException(Exception ex) {
        Throwable root = rootCauseOf(ex);
        String lowerMessage = messageOf(root).toLowerCase(Locale.ROOT);

        if (containsAny(lowerMessage, "communications link failure", "connection refused", "connect timed out", "could not open jdbc connection")) {
            return DataModuleException.unavailable(
                    "DATA_DB_CONNECTION_FAILED",
                    "无法连接数据模块数据库",
                    List.of("请确认 MySQL 服务已启动，端口和连接地址配置正确"),
                    "可优先检查宿主机本地 MySQL 服务，以及 .env / app.env 中的数据源配置",
                    ex
            );
        }
        if (containsAny(lowerMessage, "access denied", "authentication failed")) {
            return DataModuleException.unavailable(
                    "DATA_DB_AUTH_FAILED",
                    "数据模块数据库认证失败",
                    List.of("数据库用户名或密码可能不正确"),
                    "请检查 data.module.datasource.username 和 data.module.datasource.password 配置",
                    ex
            );
        }
        if (containsAny(lowerMessage, "unknown database")) {
            return DataModuleException.unavailable(
                    "DATA_DB_NOT_FOUND",
                    "数据模块数据库不存在",
                    List.of("当前数据库名称尚未创建"),
                    "请先初始化 airporteast2 数据库后再试",
                    ex
            );
        }
        if (containsAny(lowerMessage, "doesn't exist", "does not exist", "unknown table")) {
            String tableName = extractMissingTableName(messageOf(root));
            return DataModuleException.unavailable(
                    "DATA_DB_TABLE_MISSING",
                    "数据模块所需数据表不存在或未初始化",
                    List.of("系统在读取 " + tableName + " 时未找到对应表"),
                    "请执行 deploy/sql/mysql 下的初始化脚本后重试",
                    ex
            );
        }
        if (containsAny(lowerMessage, "data too long for column", "value too long")) {
            return DataModuleException.badRequest(
                    "DATA_DB_VALUE_TOO_LONG",
                    "导入数据存在过长字段，无法保存",
                    List.of("请检查 Excel 中的文本列是否超出系统长度限制"),
                    "缩短超长字段后重新导入",
                    ex
            );
        }
        if (containsAny(lowerMessage, "duplicate entry")) {
            return DataModuleException.conflict(
                    "DATA_DB_DUPLICATE_ENTRY",
                    "存在重复数据，无法完成保存",
                    List.of("请检查 Excel 中是否包含重复记录"),
                    "去重后重新导入"
            );
        }
        if (containsAny(lowerMessage, "incorrect date value", "date/time field value out of range")) {
            return DataModuleException.badRequest(
                    "DATA_DB_DATE_INVALID",
                    "日期数据格式不正确，无法保存",
                    List.of("请将 Excel 中的日期统一为 yyyy-MM-dd 或 Excel 标准日期格式"),
                    "修正日期后再导入",
                    ex
            );
        }
        return DataModuleException.internal(
                "DATA_DB_OPERATION_FAILED",
                "数据模块数据保存失败",
                List.of("数据库执行未成功，请稍后重试"),
                "如多次失败，请结合 requestId 排查后端日志",
                ex
        );
    }

    private String defaultMessageFor(HttpStatus status) {
        if (status == HttpStatus.BAD_REQUEST) {
            return DEFAULT_BAD_REQUEST_MESSAGE;
        }
        if (status == HttpStatus.SERVICE_UNAVAILABLE) {
            return DEFAULT_UNAVAILABLE_MESSAGE;
        }
        return DEFAULT_INTERNAL_MESSAGE;
    }

    private String safeMessage(String candidate, String fallback) {
        return candidate == null || candidate.isBlank() ? fallback : candidate;
    }

    private Throwable rootCauseOf(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current;
    }

    private String messageOf(Throwable throwable) {
        return throwable == null || throwable.getMessage() == null ? "" : throwable.getMessage();
    }

    private boolean containsAny(String source, String... needles) {
        for (String needle : needles) {
            if (source.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private String extractMissingTableName(String message) {
        if (message == null || message.isBlank()) {
            return "相关数据表";
        }

        String mysqlPrefix = "table '";
        int mysqlStart = message.toLowerCase(Locale.ROOT).indexOf(mysqlPrefix);
        if (mysqlStart >= 0) {
            int nameStart = mysqlStart + mysqlPrefix.length();
            int nameEnd = message.indexOf('\'', nameStart);
            if (nameEnd > nameStart) {
                return stripSchemaPrefix(message.substring(nameStart, nameEnd));
            }
        }

        String pgPrefix = "relation \"";
        int pgStart = message.toLowerCase(Locale.ROOT).indexOf(pgPrefix);
        if (pgStart >= 0) {
            int nameStart = pgStart + pgPrefix.length();
            int nameEnd = message.indexOf('"', nameStart);
            if (nameEnd > nameStart) {
                return stripSchemaPrefix(message.substring(nameStart, nameEnd));
            }
        }

        return "相关数据表";
    }

    private String stripSchemaPrefix(String tableName) {
        int dot = tableName.lastIndexOf('.');
        return dot >= 0 ? tableName.substring(dot + 1) : tableName;
    }
}
