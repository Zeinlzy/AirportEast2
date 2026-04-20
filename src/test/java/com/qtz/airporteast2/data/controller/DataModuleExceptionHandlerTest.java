package com.qtz.airporteast2.data.controller;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.qtz.airporteast2.data.exception.DataModuleException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DataModuleExceptionHandlerTest {

    private MockMvc mockMvc;
    private ListAppender<ILoggingEvent> logAppender;

    @BeforeEach
    void setUp() {
        Logger logger = (Logger) LoggerFactory.getLogger(DataModuleExceptionHandler.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        logger.addAppender(logAppender);

        mockMvc = MockMvcBuilders
                .standaloneSetup(new ThrowingController())
                .setControllerAdvice(new DataModuleExceptionHandler())
                .build();
    }

    @AfterEach
    void tearDown() {
        Logger logger = (Logger) LoggerFactory.getLogger(DataModuleExceptionHandler.class);
        logger.detachAppender(logAppender);
        logAppender.stop();
    }

    @Test
    void returnsStructuredResponseForFriendlyBusinessException() throws Exception {
        mockMvc.perform(get("/friendly-error"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("Excel模板不符合要求"))
                .andExpect(jsonPath("$.details[0]").value("缺少必填表头：桩号"))
                .andExpect(jsonPath("$.suggestion").value("请使用系统导出的模板后重新导入"));
    }

    @Test
    void mapsMissingTableErrorToActualTableName() throws Exception {
        mockMvc.perform(get("/missing-control-points-table"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(503))
                .andExpect(jsonPath("$.message").value("数据模块所需数据表不存在或未初始化"))
                .andExpect(jsonPath("$.details[0]").value("系统在读取 control_points_config 时未找到对应表"))
                .andExpect(jsonPath("$.suggestion").value("请执行 deploy/sql/mysql 下的初始化脚本后重试"));
    }

    @Test
    void returnsFriendlyMessageWhenUploadFileIsMissing() throws Exception {
        mockMvc.perform(multipart("/import"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("未检测到上传文件，请先选择 Excel 文件"));
    }

    @Test
    void hidesUnexpectedLowLevelMessage() throws Exception {
        mockMvc.perform(get("/unexpected-error"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value(500))
                .andExpect(jsonPath("$.message").value("数据模块处理失败，请稍后重试"))
                .andExpect(jsonPath("$.details[0]").value("如果问题持续，请将 requestId 提供给管理员协助排查"));
    }

    @Test
    void logsBusinessConflictWithoutStackTrace() throws Exception {
        mockMvc.perform(get("/friendly-error"))
                .andExpect(status().isBadRequest());

        ILoggingEvent event = lastLogEvent();

        assertEquals(Level.WARN, event.getLevel());
        assertNull(event.getThrowableProxy());
        assertTrue(event.getFormattedMessage().contains("details=["));
        assertTrue(event.getFormattedMessage().contains("cause=DataModuleException"));
    }

    @Test
    void keepsStackTraceForUnexpectedServerErrors() throws Exception {
        mockMvc.perform(get("/unexpected-error"))
                .andExpect(status().isInternalServerError());

        ILoggingEvent event = lastLogEvent();

        assertEquals(Level.ERROR, event.getLevel());
        assertNotNull(event.getThrowableProxy());
    }

    private ILoggingEvent lastLogEvent() {
        return logAppender.list.get(logAppender.list.size() - 1);
    }

    @RestController
    static class ThrowingController {

        @GetMapping("/friendly-error")
        void friendlyError() {
            throw DataModuleException.badRequest(
                    "DATA_IMPORT_TEMPLATE_INVALID",
                    "Excel模板不符合要求",
                    List.of("缺少必填表头：桩号"),
                    "请使用系统导出的模板后重新导入"
            );
        }

        @GetMapping("/missing-control-points-table")
        void missingControlPointsTable() {
            throw new DataIntegrityViolationException("Table 'airporteast2.control_points_config' doesn't exist");
        }

        @PostMapping(path = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
        void importFile(@RequestPart("file") MultipartFile file) {
        }

        @GetMapping("/unexpected-error")
        void unexpectedError() {
            throw new RuntimeException("select * from project_schedule");
        }
    }
}
