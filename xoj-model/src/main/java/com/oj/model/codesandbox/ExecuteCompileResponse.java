package com.oj.model.codesandbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 编译代码响应：编译成功后返回 codeDir 供运行阶段定位代码目录
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecuteCompileResponse {

    /**
     * 代码目录标识（UUID）：编译成功后返回，运行 / 清理阶段用它定位代码目录
     */
    private String codeDir;

    /**
     * 编译退出码：非 0 表示编译失败（此时 codeDir 为空，代码目录已清理）
     */
    private Integer exitValue;

    /**
     * 编译失败时的错误信息（编译器 stderr），如 javac / g++ 报错
     */
    private String message;

    /**
     * 代码文件大小（字节）
     */
    private Long codeSize;
}
