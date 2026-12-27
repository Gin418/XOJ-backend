package com.oj.xojjudgeservice.judge.codesandbox.impl;

import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONUtil;
import com.oj.common.common.ErrorCode;
import com.oj.common.exception.BusinessException;
import com.oj.xojjudgeservice.judge.codesandbox.CodeSandbox;
import com.oj.model.codesandbox.CleanupRequest;
import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;
import org.apache.commons.lang3.StringUtils;

/**
 * 远程代码沙箱（实际调用接口的沙箱，编译 / 运行两步调用）
 */
public class RemoteCodeSandbox implements CodeSandbox {

    // 定义鉴权请求头和密钥
    private static final String AUTH_REQUEST_HEADER = "auth";

    private static final String AUTH_REQUEST_SECRET = "secretKey";

    private static final String BASE_URL = "http://localhost:8090";


    @Override
    public ExecuteCompileResponse compileCode(ExecuteCompileRequest executeCompileRequest) {
        System.out.println("远程代码沙箱：编译代码");
        String responseStr = doPost(BASE_URL + "/compileCode", executeCompileRequest);
        return JSONUtil.toBean(responseStr, ExecuteCompileResponse.class);
    }

    @Override
    public ExecuteCodeResponse runCode(ExecuteRunRequest executeRunRequest) {
        System.out.println("远程代码沙箱：运行代码");
        String responseStr = doPost(BASE_URL + "/runCode", executeRunRequest);
        return JSONUtil.toBean(responseStr, ExecuteCodeResponse.class);
    }

    @Override
    public boolean cleanupCode(String codeDir) {
        System.out.println("远程代码沙箱：清理代码目录");
        String responseStr = doPost(BASE_URL + "/cleanupCode", CleanupRequest.builder().codeDir(codeDir).build());
        return Boolean.parseBoolean(responseStr);
    }

    /**
     * 带鉴权头调用远程沙箱接口，返回响应字符串
     */
    private String doPost(String url, Object requestBody) {
        String json = JSONUtil.toJsonStr(requestBody);
        String responseStr = HttpUtil.createPost(url)
                .header(AUTH_REQUEST_HEADER, AUTH_REQUEST_SECRET)
                .body(json)
                .timeout(10000)
                .execute()
                .body();
        if (StringUtils.isBlank(responseStr)) {
            throw new BusinessException(ErrorCode.API_REQUEST_ERROR, url + " remoteSandbox error, message = " + responseStr);
        }
        return responseStr;
    }
}
