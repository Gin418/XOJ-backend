package com.oj.xojjudgeservice.judge.codesandbox.impl;

import com.oj.xojjudgeservice.judge.codesandbox.CodeSandbox;
import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;
import com.oj.model.codesandbox.JudgeInfo;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 示例代码沙箱（仅为了跑通业务流程，编译 / 运行两步均为本地模拟）
 */
@Slf4j
public class ExampleCodeSandbox implements CodeSandbox {
    @Override
    public ExecuteCompileResponse compileCode(ExecuteCompileRequest executeCompileRequest) {
        ExecuteCompileResponse compileResponse = new ExecuteCompileResponse();
        compileResponse.setCodeDir("example");
        compileResponse.setExitValue(0);
        compileResponse.setCodeSize((long) executeCompileRequest.getCode().getBytes(StandardCharsets.UTF_8).length);
        return compileResponse;
    }

    @Override
    public ExecuteCodeResponse runCode(ExecuteRunRequest executeRunRequest) {
        List<String> inputList = executeRunRequest.getInputList();
        ExecuteCodeResponse executeCodeResponse = new ExecuteCodeResponse();
        executeCodeResponse.setOutputList(inputList);
        executeCodeResponse.setMessage("测试执行成功");
        JudgeInfo judgeInfo = new JudgeInfo();
        judgeInfo.setMemory(100L);
        judgeInfo.setTime(100L);
        executeCodeResponse.setJudgeInfo(judgeInfo);
        return executeCodeResponse;
    }

    @Override
    public boolean cleanupCode(String codeDir) {
        return true;
    }
}
