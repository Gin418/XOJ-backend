package com.oj.xojjudgeservice.judge.codesandbox;

import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;

/**
 * 代码沙箱接口定义：支持“编译 / 运行”两步调用，判题机可在两步之间更新判题状态（正在编译 → 正在测评）
 */
public interface CodeSandbox {

    /**
     * 编译代码：编译成功后返回 codeDir，供运行阶段定位代码目录
     *
     * @param executeCompileRequest
     * @return
     */
    ExecuteCompileResponse compileCode(ExecuteCompileRequest executeCompileRequest);

    /**
     * 运行代码：按 codeDir 定位代码目录执行，cleanup 为 true 时运行完清理代码目录
     *
     * @param executeRunRequest
     * @return
     */
    ExecuteCodeResponse runCode(ExecuteRunRequest executeRunRequest);

    /**
     * 清理代码目录：判题机兜底使用（如编译成功后放弃判题）
     *
     * @param codeDir
     * @return
     */
    boolean cleanupCode(String codeDir);
}
