package com.oj.model.codesandbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 运行代码请求（两步调用第二步）
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ExecuteRunRequest {

    /**
     * 代码目录标识（compileCode 返回的 codeDir）
     */
    private String codeDir;

    private String language;

    /**
     * 测试输入列表：一次运行可传多个用例；判题机需要逐用例实时持久化时，可每个用例单独调用
     */
    private List<String> inputList;

    /**
     * 时间限制（ms）
     */
    private Long timeLimit;

    /**
     * 内存限制（MB）
     */
    private Long memoryLimit;

    /**
     * 是否清理代码目录：最后一个用例传 true，运行完成后删除代码目录
     */
    private Boolean cleanup;
}
