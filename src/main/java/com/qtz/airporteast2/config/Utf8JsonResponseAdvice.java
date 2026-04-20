package com.qtz.airporteast2.config;

import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.AbstractJackson2HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

import java.nio.charset.StandardCharsets;

/**
 * UTF-8 JSON 响应处理器
 * 通过 ResponseBodyAdvice 拦截控制器返回的响应，确保所有 JSON 响应使用 UTF-8 编码
 * 这样可以避免中文等非 ASCII 字符在响应中出现乱码问题
 */
@ControllerAdvice(annotations = Controller.class) // 全局控制器增强器，仅对 @Controller 注解的类生效
public class Utf8JsonResponseAdvice implements ResponseBodyAdvice<Object> {

    /**
     * 判断是否需要对当前响应进行处理
     * 只有当此方法返回 true 时，beforeBodyWrite 方法才会被调用
     *
     * @param returnType    控制器方法的返回类型，包含方法声明的详细信息
     * @param converterType 用于将响应体转换为 HTTP 响应的消息转换器类型
     * @return true 表示需要处理此响应，false 表示跳过处理
     */
    @Override
    public boolean supports(
            MethodParameter returnType,
            Class<? extends HttpMessageConverter<?>> converterType
    ) {
        // 判断转换器类型是否为 Jackson 的 JSON 消息转换器
        // 只有使用 Jackson 处理 JSON 的响应才需要进行 UTF-8 编码处理
        return AbstractJackson2HttpMessageConverter.class.isAssignableFrom(converterType);
    }

    /**
     * 在响应体写入之前进行处理
     * 此方法在 supports 返回 true 时被调用，可以在响应返回给客户端前修改响应头或响应体
     *
     * @param body                  控制器方法返回的响应体对象
     * @param returnType            控制器方法的返回类型
     * @param selectedContentType   已选择的媒体类型（如 application/json）
     * @param selectedConverterType 已选择的消息转换器类型
     * @param request               当前 HTTP 请求对象
     * @param response              当前 HTTP 响应对象，可修改响应头
     * @return 处理后的响应体对象（此处直接返回原对象，只修改响应头）
     */
    @Override
    public Object beforeBodyWrite(
            Object body,
            MethodParameter returnType,
            MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType,
            ServerHttpRequest request,
            ServerHttpResponse response
    ) {
        // 判断当前响应的媒体类型是否为 JSON 或类似 JSON 的类型
        if (isJsonLike(selectedContentType)) {
            // 将响应的 Content-Type 修改为带 UTF-8 编码的媒体类型
            // 例如：application/json -> application/json;charset=UTF-8
            response.getHeaders().setContentType(withUtf8(selectedContentType));
        }
        // 直接返回原始响应体，不做任何修改
        return body;
    }

    /**
     * 判断给定的媒体类型是否为 JSON 类型
     *
     * @param mediaType 待判断的媒体类型对象
     * @return true 表示是 JSON 类型，false 表示不是
     */
    private boolean isJsonLike(MediaType mediaType) {
        // 如果媒体类型为 null，默认当作 JSON 类型处理
        if (mediaType == null) {
            return true;
        }
        // 获取媒体类型的子类型（如 application/json 中的 "json"）
        String subtype = mediaType.getSubtype();
        // 判断是否为 application/json 或子类型包含 "json" 字符串
        return MediaType.APPLICATION_JSON.includes(mediaType)
                || (subtype != null && subtype.toLowerCase().contains("json"));
    }

    /**
     * 将媒体类型转换为带 UTF-8 字符集的媒体类型
     *
     * @param mediaType 原始媒体类型对象
     * @return 带 UTF-8 编码的新媒体类型对象
     */
    private MediaType withUtf8(MediaType mediaType) {
        // 如果原始媒体类型为 null，返回默认的 application/json;charset=UTF-8
        if (mediaType == null) {
            return new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8);
        }
        // 保留原始媒体类型的类型和子类型，仅修改字符集为 UTF-8
        // 例如：application/json -> application/json;charset=UTF-8
        return new MediaType(mediaType.getType(), mediaType.getSubtype(), StandardCharsets.UTF_8);
    }
}
