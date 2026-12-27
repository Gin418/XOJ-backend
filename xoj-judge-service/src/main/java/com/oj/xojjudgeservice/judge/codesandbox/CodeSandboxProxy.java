package com.oj.xojjudgeservice.judge.codesandbox;

import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class CodeSandboxProxy implements CodeSandbox {

    private final CodeSandbox codeSandbox;


    public CodeSandboxProxy(CodeSandbox codeSandbox) {
        this.codeSandbox = codeSandbox;
    }

    @Override
    public ExecuteCompileResponse compileCode(ExecuteCompileRequest executeCompileRequest) {
        log.info("代码沙箱编译请求信息：" + executeCompileRequest.toString());
        ExecuteCompileResponse compileResponse = codeSandbox.compileCode(executeCompileRequest);
        log.info("代码沙箱编译响应信息：" + compileResponse.toString());
        return compileResponse;
    }

    @Override
    public ExecuteCodeResponse runCode(ExecuteRunRequest executeRunRequest) {
        log.info("代码沙箱运行请求信息：" + executeRunRequest.toString());
        ExecuteCodeResponse executeCodeResponse = codeSandbox.runCode(executeRunRequest);
        log.info("代码沙箱运行响应信息：" + executeCodeResponse.toString());
        return executeCodeResponse;
    }

    @Override
    public boolean cleanupCode(String codeDir) {
        log.info("代码沙箱清理请求信息：" + codeDir);
        boolean result = codeSandbox.cleanupCode(codeDir);
        log.info("代码沙箱清理响应信息：" + result);
        return result;
    }
}
