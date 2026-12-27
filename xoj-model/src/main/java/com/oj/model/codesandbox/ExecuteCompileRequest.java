package com.oj.model.codesandbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 编译代码请求（两步调用第一步）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecuteCompileRequest {

    private String code;

    private String language;
}
