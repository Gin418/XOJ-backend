package com.oj.xojjudgeservice.judge.codesandbox.impl;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.thread.ThreadUtil;
import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.oj.common.common.ErrorCode;
import com.oj.common.exception.BusinessException;
import com.oj.model.codesandbox.ExecuteCodeRequest;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;
import com.oj.model.codesandbox.JudgeInfo;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.model.enums.QuestionSubmitLanguageEnum;
import com.oj.xojjudgeservice.judge.codesandbox.CodeSandbox;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * 第三方代码沙箱（Judge0）：调用公开 Judge0 CE 实例执行代码，接口行为与其余沙箱一致，
 * 通过配置 codesandbox.type=thirdParty 即可随时替换
 */
@Slf4j
public class ThirdPartyCodeSandbox
        implements CodeSandbox {

    /**
     * Judge0 状态码：1-排队中（In Queue），2-执行中（Processing），其余均为终态
     */
    private static final int JUDGE0_STATUS_IN_QUEUE = 1;

    private static final int JUDGE0_STATUS_PROCESSING = 2;

    private static final int JUDGE0_STATUS_COMPILATION_ERROR = 6;

    private static final int JUDGE0_STATUS_NONZERO_EXIT = 11;

    private static final int JUDGE0_STATUS_INTERNAL_ERROR = 13;

    private static final int JUDGE0_STATUS_EXEC_FORMAT_ERROR = 14;

    /**
     * Judge0 CE 各语言对应的 language_id
     */
    private static final int LANG_C = 50;

    private static final int LANG_CPP = 54;

    private static final int LANG_JAVA = 62;

    private static final int LANG_PYTHON3 = 71;

    /**
     * Judge0 提交接口地址（公开 CE 实例）
     */
//    private static final String SUBMISSIONS_URL = "https://ce.judge0.com/submissions";
    private static final String SUBMISSIONS_URL = "http://192.168.111.131:2358/submissions";

    /**
     * 轮询间隔（毫秒）与最大轮询次数（最长等待约 60 秒）
     */
    private static final long POLL_INTERVAL_MILLIS = 500L;

    private static final int MAX_POLL_TIMES = 120;
    /**
     * 编译阶段缓存的源码与语言：Judge0 每次提交都需携带源码，运行阶段按此提交；
     * 工厂每次判题创建新沙箱实例，单个实例只服务一次判题流程，无需考虑并发
     */
    private String sourceCode;

    private Integer languageId;

    public JSONObject getResult(String token) {
        Map<String, Object> params = new HashMap<>();
        params.put("base64_encoded", true);
        params.put("fields", "stdout,token,status,time,wall_time,memory,message,compile_output,stderr");
        // 提交后轮询获取执行结果：1（排队中）/ 2（执行中）继续等待，进入终态后返回
        for (int i = 0; i < MAX_POLL_TIMES; i++) {
            log.info("第 {} 轮询获取执行结果，token = {}", i, token);
            String response = doGet(SUBMISSIONS_URL + "/" + token, params);
            JSONObject result = JSONUtil.parseObj(response);
            Integer statusId = parseStatusId(result);
            if (statusId != null && statusId != JUDGE0_STATUS_IN_QUEUE && statusId != JUDGE0_STATUS_PROCESSING) {
                return result;
            }
            ThreadUtil.sleep(POLL_INTERVAL_MILLIS);
        }
        throw new BusinessException(ErrorCode.API_REQUEST_ERROR, "Judge0 执行结果轮询超时，token = " + token);
    }

    /**
     * 提交代码到 Judge0，返回 token
     */
    private String submit(String sourceCode, int languageId, String stdin, long cpuTimeSeconds, long memoryKb) {
        Map<String, Object> params = new HashMap<>();
        params.put("language_id", languageId);
        params.put("source_code", sourceCode);
        params.put("stdin", stdin);
        params.put("wall_time_limit", cpuTimeSeconds);
        params.put("cpu_time_limit", 15);
        params.put("memory_limit", Math.min(512000, memoryKb));
        String s = doPost(SUBMISSIONS_URL + "?base64_encoded=false&wait=false", params);
        return JSONUtil.parseObj(s).getStr("token");
    }

    /**
     * 提交执行并轮询，返回 Judge0 终态响应 JSON
     */
    private JSONObject submitAndPoll(String sourceCode, int languageId, String stdin, long cpuTimeSeconds, long memoryKb) {
        String token = submit(sourceCode, languageId, stdin, cpuTimeSeconds, memoryKb);
        return getResult(token);
    }

    /**
     * 从 Judge0 响应中解析状态码（status.id），响应缺失状态信息时返回 null
     */
    private Integer parseStatusId(JSONObject result) {
        Object statusIdObj = result.getByPath("status.id");
        return statusIdObj == null ? null : Integer.parseInt(statusIdObj.toString());
    }

    @Override
    public ExecuteCompileResponse compileCode(ExecuteCompileRequest executeCompileRequest) {
        sourceCode = executeCompileRequest.getCode();
        languageId = getLanguageId(executeCompileRequest.getLanguage());
        long codeSize = sourceCode.getBytes(StandardCharsets.UTF_8).length;
        // Judge0 编译与运行在一次提交中完成，无需单独编译：此处仅缓存源码并返回成功，
        // 编译错误将在 runCode 中体现（状态 6 映射为 Compile_Error）
        return ExecuteCompileResponse.builder()
                .codeDir("judge0")
                .exitValue(0)
                .codeSize(codeSize)
                .build();
    }

    @Override
    public ExecuteCodeResponse runCode(ExecuteRunRequest executeRunRequest) {
        if (sourceCode == null || languageId == null) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "Judge0 沙箱尚未编译，无法运行");
        }
        String stdin = CollectionUtils.isNotEmpty(executeRunRequest.getInputList())
                ? executeRunRequest.getInputList().get(0) : "";
        // 时间限制 ms 转秒（Judge0 cpu_time_limit 单位为秒）；内存限制 MB 转 KB（memory_limit 单位为 KB）
        long cpuTimeSeconds = executeRunRequest.getTimeLimit() == null || executeRunRequest.getTimeLimit() <= 0
                ? 2 : Math.max(1, executeRunRequest.getTimeLimit() / 1000);
        long memoryKb = executeRunRequest.getMemoryLimit() == null || executeRunRequest.getMemoryLimit() <= 0
                ? 256 : executeRunRequest.getMemoryLimit() * 1024;
        JSONObject result = submitAndPoll(sourceCode, languageId, stdin, cpuTimeSeconds, memoryKb);
        return toExecuteCodeResponse(result);
    }

    @Override
    public boolean cleanupCode(String codeDir) {
        // Judge0 由远端托管执行，本地无代码目录需要清理
        return true;
    }

    /**
     * Judge0 响应转换为 ExecuteCodeResponse：stdout 作为输出列表；状态码映射为判题消息，
     * 正常执行完毕时 message 为空，由判题策略比对输出
     */
    private ExecuteCodeResponse toExecuteCodeResponse(JSONObject result) {
        ExecuteCodeResponse response = new ExecuteCodeResponse();
        // base64_encoded=true 时 stdout / stderr / compile_output / message 均为 base64 编码，统一解码
        String stdout = decodeBase64(result.getStr("stdout"));
        response.setOutputList(StringUtils.isNotBlank(stdout)
                ? Collections.singletonList(stdout) : Collections.emptyList());
        JudgeInfo judgeInfo = new JudgeInfo();
        // Judge0 wall_time 单位为秒（字符串），转换为毫秒
        String timeStr = result.getStr("wall_time");
        if (StringUtils.isNotBlank(timeStr)) {
            judgeInfo.setTime((long) (Double.parseDouble(timeStr) * 1000));
        }
        // Judge0 memory 单位为 KB，与 JudgeInfo.memory 单位一致
        judgeInfo.setMemory(result.getInt("memory", 0).longValue());
        Integer statusId = parseStatusId(result);
        String message = toJudgeMessage(statusId);
        if (message != null) {
            response.setMessage(message);
            // 错误详情：编译错误取 compile_output，其余取 stderr / message
            String compileOutput = decodeBase64(result.getStr("compile_output"));
            String stderr = decodeBase64(result.getStr("stderr"));
            String detail = statusId != null && statusId == JUDGE0_STATUS_COMPILATION_ERROR
                    ? compileOutput
                    : (StringUtils.isNotBlank(stderr) ? stderr : decodeBase64(result.getStr("message")));
            judgeInfo.setMessage(detail);
        }
        response.setJudgeInfo(judgeInfo);
        response.setCodeSize((long) sourceCode.getBytes(StandardCharsets.UTF_8).length);
        return response;
    }

    /**
     * base64 解码（Judge0 以 base64_encoded=true 返回时使用），空值原样返回
     */
    private String decodeBase64(String value) {
        if (StringUtils.isBlank(value)) {
            return value;
        }
        return new String(Base64.decode(value), StandardCharsets.UTF_8);
    }

    /**
     * Judge0 状态码映射为判题消息（JudgeInfoMessageEnum value），正常执行完毕返回 null
     */
    private String toJudgeMessage(Integer statusId) {
        if (statusId == null) {
            return JudgeInfoMessageEnum.INTERNAL_ERROR.getValue();
        }
        switch (statusId) {
            case JUDGE0_STATUS_COMPILATION_ERROR:
                return JudgeInfoMessageEnum.COMPILE_ERROR.getValue();
            case 5:
                return JudgeInfoMessageEnum.TIME_LIMIT_EXCEEDED.getValue();
            case JUDGE0_STATUS_NONZERO_EXIT:
                return JudgeInfoMessageEnum.MEMORY_LIMIT_EXCEEDED.getValue();
            case JUDGE0_STATUS_INTERNAL_ERROR:
                return JudgeInfoMessageEnum.INTERNAL_ERROR.getValue();
            case JUDGE0_STATUS_EXEC_FORMAT_ERROR:
                return JudgeInfoMessageEnum.FILE_ERROR.getValue();
            default:
                // 7-10 / 12：运行时信号错误（SIGSEGV / SIGFPE / SIGABRT 等）
                if (statusId >= 7 && statusId <= 12) {
                    return JudgeInfoMessageEnum.SIGNALLED.getValue();
                }
                // 3 Accepted / 4 Wrong Answer：程序正常执行完毕，输出交由判题策略比对
                return null;
        }
    }

    /**
     * 编程语言映射为 Judge0 language_id
     */
    private int getLanguageId(String language) {
        QuestionSubmitLanguageEnum languageEnum = QuestionSubmitLanguageEnum.getEnumByLanguage(language);
        if (languageEnum == null) {
            // 兼容历史数据直接存 language 字段值（java / cpp / c / python）的情况
            for (QuestionSubmitLanguageEnum anEnum : QuestionSubmitLanguageEnum.values()) {
                if (anEnum.getLanguageTitle().equalsIgnoreCase(language)) {
                    languageEnum = anEnum;
                    break;
                }
            }
        }
        if (languageEnum == null) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "Judge0 沙箱不支持的编程语言: " + language);
        }
        switch (languageEnum) {
            case C:
                return LANG_C;
            case CPLUSPLUS:
                return LANG_CPP;
            case JAVA:
                return LANG_JAVA;
            case PYTHON:
                return LANG_PYTHON3;
            default:
                throw new BusinessException(ErrorCode.PARAMS_ERROR, "Judge0 沙箱不支持的编程语言: " + language);
        }
    }

    private String doPost(String url, Object requestBody) {
        String json = JSONUtil.toJsonStr(requestBody);
        String responseStr = HttpUtil.createPost(url)
                .body(json)
//                .timeout(10000)
                .execute()
                .body();
        log.info("url: {}, req: {}, resp: {}", url, json, responseStr);
        if (StringUtils.isBlank(responseStr)) {
            throw new BusinessException(ErrorCode.API_REQUEST_ERROR, url + " ThirdPartyCodeSandbox error, message = " + responseStr);
        }
        return responseStr;
    }

    private String doGet(String url, Map<String, Object> params) {
        HttpRequest request = HttpUtil.createGet(url);
//                .timeout(10000);
        if (params != null && !params.isEmpty()) {
            // GET 请求的 form() 会把参数拼接到 query string 上
            request.form(params);
        }
        String responseStr = request.execute().body();
        log.info("url: {}, params: {}, resp: {}", url, params, responseStr);
        if (StringUtils.isBlank(responseStr)) {
            throw new BusinessException(ErrorCode.API_REQUEST_ERROR, url + " ThirdPartyCodeSandbox error, message = " + responseStr);
        }
        return responseStr;
    }

}
