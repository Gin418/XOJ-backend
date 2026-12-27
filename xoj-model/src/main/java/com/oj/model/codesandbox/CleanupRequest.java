package com.oj.model.codesandbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 清理代码目录请求：判题机兜底使用（如编译成功后放弃判题）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CleanupRequest {

    /**
     * 代码目录标识（compileCode 返回的 codeDir）
     */
    private String codeDir;
}
