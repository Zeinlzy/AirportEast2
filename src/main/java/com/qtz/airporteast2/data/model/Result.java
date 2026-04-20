package com.qtz.airporteast2.data.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "\u7edf\u4e00 API \u54cd\u5e94")
public class Result<T> {

    @Schema(description = "\u72b6\u6001\u7801", example = "200")
    private int code;

    @Schema(description = "\u54cd\u5e94\u6d88\u606f", example = "\u6210\u529f")
    private String message;

    @Schema(description = "\u54cd\u5e94\u6570\u636e")
    private T data;

    @Schema(description = "\u9519\u8bef\u8be6\u60c5\uff0c\u4ec5\u5728\u5931\u8d25\u65f6\u8fd4\u56de")
    private List<String> details;

    @Schema(description = "\u5904\u7406\u5efa\u8bae\uff0c\u4ec5\u5728\u5931\u8d25\u65f6\u8fd4\u56de")
    private String suggestion;

    public static <T> Result<T> ok(T data) {
        Result<T> result = new Result<>();
        result.setCode(ResultCode.SUCCESS.getCode());
        result.setMessage(ResultCode.SUCCESS.getMessage());
        result.setData(data);
        return result;
    }

    public static <T> Result<T> ok() {
        return ok(null);
    }

    public static <T> Result<T> error(ResultCode resultCode, String message) {
        return error(resultCode, message, List.of(), null);
    }

    public static <T> Result<T> error(ResultCode resultCode, String message, List<String> details, String suggestion) {
        Result<T> result = new Result<>();
        result.setCode(resultCode.getCode());
        result.setMessage(message);
        result.setDetails(details == null ? List.of() : List.copyOf(details));
        result.setSuggestion(suggestion);
        return result;
    }

    public int getCode() { return code; }
    public void setCode(int code) { this.code = code; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    public T getData() { return data; }
    public void setData(T data) { this.data = data; }
    public List<String> getDetails() { return details; }
    public void setDetails(List<String> details) { this.details = details; }
    public String getSuggestion() { return suggestion; }
    public void setSuggestion(String suggestion) { this.suggestion = suggestion; }
}