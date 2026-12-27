package com.oj.xojjudgeservice.judge;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.oj.xojjudgeservice.judge.codesandbox.CodeSandbox;
import com.oj.xojjudgeservice.judge.codesandbox.CodeSandboxFactory;
import com.oj.xojjudgeservice.judge.codesandbox.CodeSandboxProxy;
import com.oj.xojjudgeservice.judge.strategy.JudgeStrategy;
import com.oj.xojjudgeservice.rabbitmq.SubmitResultEventProducer;
import com.oj.xojjudgeservice.rabbitmq.SubmitStatusEventProducer;
import com.oj.common.common.ErrorCode;
import com.oj.common.constant.RedisConstant;
import com.oj.common.enums.OSSEnum;
import com.oj.common.exception.BusinessException;
import com.oj.common.utils.OSSUtil;
import com.oj.common.utils.ZipUtil;
import com.oj.model.codesandbox.ExecuteCompileRequest;
import com.oj.model.codesandbox.ExecuteCompileResponse;
import com.oj.model.codesandbox.ExecuteCodeResponse;
import com.oj.model.codesandbox.ExecuteRunRequest;
import com.oj.model.codesandbox.JudgeInfo;
import com.oj.model.dto.competition.CompetitionQuestionAcceptUpdateRequest;
import com.oj.model.dto.question.JudgeCase;
import com.oj.model.dto.question.JudgeConfig;
import com.oj.model.entity.Question;
import com.oj.model.entity.QuestionSubmit;
import com.oj.model.enums.JudgeInfoMessageEnum;
import com.oj.model.enums.QuestionSubmitLanguageEnum;
import com.oj.model.vo.JudgeCaseResult;
import com.oj.xojserviceclient.service.CompetitionFeignClient;
import com.oj.xojserviceclient.service.QuestionFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
public class JudgeServiceImpl implements JudgeService {

    @Resource
    private QuestionFeignClient questionFeignClient;

    @Resource
    private CompetitionFeignClient competitionFeignClient;

    @Resource
    private JudgeManager judgeManager;

    @Resource
    private SubmitResultEventProducer submitResultEventProducer;

    @Resource
    private SubmitStatusEventProducer submitStatusEventProducer;

    @Value("${codesandbox.type:example}")
    private String type;

    @Resource
    private StringRedisTemplate stringRedisTemplate;


    @Override
    public QuestionSubmit doJudge(long questionSubmitId) {
        // 1）传入题目的提交 id，获取到对应的题目、提交信息（包含代码、编程语言等）
        QuestionSubmit questionSubmit = questionFeignClient.getQuestionSubmitById(questionSubmitId);
        if (questionSubmit == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "提交信息不存在");
        }
        Long questionId = questionSubmit.getQuestionId();
        Question question = questionFeignClient.getQuestionById(questionId);
        if (question == null) {
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "题目不存在");
        }
        // 2）如果题目提交状态不为等待评测，就不用重复执行了（判题状态由 status 字段承载）
        if (!JudgeInfoMessageEnum.WAITING_JUDGE.getValue().equals(questionSubmit.getStatus())) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "题目正在评测中");
        }
        // 3）更改判题（题目提交）的状态为 “正在编译”，防止重复执行
        updateSubmitStatus(questionSubmitId, JudgeInfoMessageEnum.COMPILING.getValue());
        // 广播状态变更事件，由 user-service 通过 SSE 推送给提交者
        submitStatusEventProducer.sendSubmitStatusEvent(questionSubmitId, questionSubmit.getUserId(),
                JudgeInfoMessageEnum.COMPILING.getValue());
        // 4）调用沙箱，获取到执行结果（编译 / 运行两步调用）
        CodeSandbox codeSandbox = CodeSandboxFactory.newInstance(type);
        codeSandbox = new CodeSandboxProxy(codeSandbox);
        String language = questionSubmit.getLanguage();
        String code = questionSubmit.getCode();
        // 获取输入用例（从 inOutPath 目录下读取 *.in 文件，期望输出对应同名 .out 文件）
        String inOutPath = question.getInOutPath();
        List<JudgeCase> judgeCaseList = readJudgeCasesFromPath(inOutPath, questionId);

        String judgeConfigStr = question.getJudgeConfig();
        JudgeConfig judgeConfig = JSONUtil.toBean(judgeConfigStr, JudgeConfig.class);
        List<String> inputList = judgeCaseList.stream().map(JudgeCase::getInput).collect(Collectors.toList());
        // 编译代码（两步调用第一步）：编译失败直接置为“编译错误”（沙箱已自行清理代码目录），无需运行
        ExecuteCompileRequest compileRequest = ExecuteCompileRequest.builder()
                .code(code)
                .language(language)
                .build();
        ExecuteCompileResponse compileResponse = codeSandbox.compileCode(compileRequest);
        if (compileResponse.getExitValue() != null && compileResponse.getExitValue() != 0) {
            // 编译失败：保存编译器错误信息（如 javac / g++ 报错）
            JudgeInfo compileErrorJudgeInfo = new JudgeInfo();
            compileErrorJudgeInfo.setMessage(StrUtil.isNotBlank(compileResponse.getMessage())
                    ? compileResponse.getMessage() : "编译失败");
            compileErrorJudgeInfo.setTotalTestCaseCount(judgeCaseList.size());
            QuestionSubmit questionSubmitUpdate = new QuestionSubmit();
            questionSubmitUpdate.setId(questionSubmitId);
            questionSubmitUpdate.setStatus(JudgeInfoMessageEnum.COMPILE_ERROR.getValue());
            questionSubmitUpdate.setJudgeInfo(JSONUtil.toJsonStr(compileErrorJudgeInfo));
            questionSubmitUpdate.setCodeSize(compileResponse.getCodeSize());
            boolean update = questionFeignClient.updateQuestionSubmitById(questionSubmitUpdate);
            if (!update) {
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "题目状态更新错误");
            }
            // 最终状态已落库，清除 Redis 中的过程状态
            clearSubmitStatusCache(questionSubmitId);
            // 通知竞赛服务更新榜单缓存（失败仅记录日志，不影响判题主流程）
            submitResultEventProducer.sendSubmitFinishedEvent(questionSubmit, JudgeInfoMessageEnum.COMPILE_ERROR.getValue());
            // 广播状态变更事件，由 user-service 通过 SSE 推送给提交者
            submitStatusEventProducer.sendSubmitStatusEvent(questionSubmitId, questionSubmit.getUserId(),
                    JudgeInfoMessageEnum.COMPILE_ERROR.getValue());
            return questionFeignClient.getQuestionSubmitById(questionSubmitId);
        }
        // 编译成功：更改判题状态为 “正在测评”
        updateSubmitStatus(questionSubmitId, JudgeInfoMessageEnum.JUDGING.getValue());
        // 广播状态变更事件，由 user-service 通过 SSE 推送给提交者
        submitStatusEventProducer.sendSubmitStatusEvent(questionSubmitId, questionSubmit.getUserId(),
                JudgeInfoMessageEnum.JUDGING.getValue());
        // 按题目配置的判题模式选择输出比对策略
        JudgeStrategy judgeStrategy = judgeManager.getStrategy(judgeConfig);
        // 运行代码（两步调用第二步）：每个用例单独调用 runCode 并立即判题，非 AC 的用例出现后不再执行后续用例；
        // 最后一个用例传 cleanup=true 清理代码目录，中途停止时兜底调用清理接口
        RunCaseResult runResult = runAllCases(codeSandbox, compileResponse, judgeStrategy, language,
                inputList, judgeCaseList, judgeConfig.getTimeLimit(), judgeConfig.getMemoryLimit());
        // 提前停止后未运行的用例补 NOT_RUN 条目，便于前端完整展示
        List<JudgeCaseResult> caseResults = runResult.getCaseResults();
        // 5）修改数据库中的判题结果（判题结果写入 status，judgeInfo 保存资源统计，caseResults 单独保存逐用例执行情况）
        QuestionSubmit questionSubmitUpdate = new QuestionSubmit();
        questionSubmitUpdate.setId(questionSubmitId);
        Map<String, Object> judgeInfoJson = new HashMap<>();
        judgeInfoJson.put("time", runResult.getJudgeInfo().getTime());
        judgeInfoJson.put("memory", runResult.getJudgeInfo().getMemory());
        judgeInfoJson.put("message", runResult.getJudgeInfo().getMessage());
        judgeInfoJson.put("totalTestCaseCount", judgeCaseList.size());
        questionSubmitUpdate.setJudgeInfo(JSONUtil.toJsonStr(judgeInfoJson));
        questionSubmitUpdate.setCaseResults(JSONUtil.toJsonStr(caseResults));
        questionSubmitUpdate.setStatus(runResult.getStatus());
        questionSubmitUpdate.setCodeSize(runResult.getCodeSize() != null
                ? runResult.getCodeSize() : compileResponse.getCodeSize());
        boolean update = questionFeignClient.updateQuestionSubmitById(questionSubmitUpdate);
        if (!update) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "题目状态更新错误");
        }
        // 最终状态已落库，清除 Redis 中的过程状态
        clearSubmitStatusCache(questionSubmitId);
        // 通知竞赛服务更新榜单缓存（失败仅记录日志，不影响判题主流程）
        submitResultEventProducer.sendSubmitFinishedEvent(questionSubmit, runResult.getStatus());
        // 广播状态变更事件，由 user-service 通过 SSE 推送给提交者
        submitStatusEventProducer.sendSubmitStatusEvent(questionSubmitId, questionSubmit.getUserId(), runResult.getStatus());
        // 判题通过时，题目通过数 +1
        if (JudgeInfoMessageEnum.ACCEPTED.getValue().equals(runResult.getStatus())) {
            questionFeignClient.updateQuestionAcceptNum(questionId);
            // 竞赛提交：竞赛题目通过数 +1，按提交时间记录第一个通过的用户（首杀）
            Long competitionId = questionSubmit.getCompetitionId();
            if (competitionId != null) {
                // 首杀判定时间取提交时间（提交最早且通过者为首杀）
                CompetitionQuestionAcceptUpdateRequest acceptUpdateRequest = new CompetitionQuestionAcceptUpdateRequest();
                acceptUpdateRequest.setCompetitionId(competitionId);
                acceptUpdateRequest.setQuestionId(questionId);
                acceptUpdateRequest.setUserId(questionSubmit.getUserId());
                acceptUpdateRequest.setAcceptTime(questionSubmit.getCreateTime() != null
                        ? questionSubmit.getCreateTime() : new Date());
                competitionFeignClient.updateCompetitionQuestionAcceptNum(acceptUpdateRequest);
            }
        }
        QuestionSubmit questionSubmitResult = questionFeignClient.getQuestionSubmitById(questionSubmitId);
        return questionSubmitResult;
    }

    /**
     * 更新题目提交的判题过程状态（仅写入 Redis 不落库，最终状态落库后删除缓存）
     */
    private void updateSubmitStatus(long questionSubmitId, String status) {
        stringRedisTemplate.opsForValue().set(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmitId,
                status, RedisConstant.JUDGE_SUBMIT_STATUS_TTL_MINUTES, TimeUnit.MINUTES);
    }

    /**
     * 清除题目提交的判题过程状态缓存
     */
    private void clearSubmitStatusCache(long questionSubmitId) {
        stringRedisTemplate.delete(RedisConstant.JUDGE_SUBMIT_STATUS_KEY_PREFIX + questionSubmitId);
    }

    @Override
    public void restoreSubmitStatus(long questionSubmitId) {
        // 删除 Redis 过程状态后，状态回落到数据库中的等待判题（判题过程中数据库始终为等待判题）
        clearSubmitStatusCache(questionSubmitId);
    }

    /**
     * 逐用例调用沙箱运行接口并立即判题：每个用例单独调用 runCode，跑完一个即按判题策略与期望输出比对，
     * 非 AC 的用例（沙箱错误 / 格式错误 / 答案错误）出现后不再执行后续用例；
     * 最后一个用例传 cleanup=true 清理代码目录，中途停止时兜底调用清理接口
     *
     * @param judgeStrategy 按题目配置选定的输出比对策略
     * @return 聚合结果：提交级状态、资源统计（时间/内存取各用例最大值）与逐用例执行情况
     */
    private RunCaseResult runAllCases(CodeSandbox codeSandbox, ExecuteCompileResponse compileResponse, JudgeStrategy judgeStrategy,
                                      String language, List<String> inputList, List<JudgeCase> judgeCaseList,
                                      Long timeLimit, Long memoryLimit) {
        List<JudgeCaseResult> caseResults = new ArrayList<>();
        JudgeInfo mergedJudgeInfo = null;
        Long codeSize = null;
        // 提交级状态：全部用例通过则为 ACCEPTED，否则为第一个非 AC 用例的状态
        String status = JudgeInfoMessageEnum.ACCEPTED.getValue();
        int caseCount = inputList.size();
        String codeDir = compileResponse.getCodeDir();
        // 按语言放宽时间与内存限制（Java / Python3 翻倍，编译型语言保持原值）
        long languageFactor = getLanguageFactor(language);
        timeLimit = timeLimit == null ? null : timeLimit * languageFactor;
        memoryLimit = memoryLimit == null ? null : memoryLimit * languageFactor;
        for (int i = 0; i < caseCount; i++) {
            log.info("正在处理第 {} 个用例", i + 1);
            // 仅最后一个用例传 cleanup=true，由沙箱运行完成后清理代码目录
            ExecuteRunRequest runRequest = ExecuteRunRequest.builder()
                    .codeDir(codeDir)
                    .language(language)
                    .inputList(Collections.singletonList(inputList.get(i)))
                    .timeLimit(timeLimit)
                    .memoryLimit(memoryLimit)
                    .cleanup(i == caseCount - 1)
                    .build();
            ExecuteCodeResponse caseResponse;
            try {
                caseResponse = codeSandbox.runCode(runRequest);
            } catch (Exception e) {
                // 运行阶段异常（如网络错误）：兜底调用清理接口，避免沙箱残留代码目录
                codeSandbox.cleanupCode(codeDir);
                throw e;
            }
            if (caseResponse == null) {
                codeSandbox.cleanupCode(codeDir);
                throw new BusinessException(ErrorCode.SYSTEM_ERROR, "沙箱运行接口返回为空");
            }
            // 聚合资源统计：时间/内存取各用例最大值，错误信息取首个
            JudgeInfo caseJudgeInfo = caseResponse.getJudgeInfo();
            if (caseJudgeInfo != null) {
                if (mergedJudgeInfo == null) {
                    mergedJudgeInfo = caseJudgeInfo;
                } else {
                    if (caseJudgeInfo.getTime() != null && (mergedJudgeInfo.getTime() == null
                            || caseJudgeInfo.getTime() > mergedJudgeInfo.getTime())) {
                        mergedJudgeInfo.setTime(caseJudgeInfo.getTime());
                    }
                    if (caseJudgeInfo.getMemory() != null && (mergedJudgeInfo.getMemory() == null
                            || caseJudgeInfo.getMemory() > mergedJudgeInfo.getMemory())) {
                        mergedJudgeInfo.setMemory(caseJudgeInfo.getMemory());
                    }
                    if (StrUtil.isBlank(compileResponse.getMessage()) && StrUtil.isNotBlank(compileResponse.getMessage())) {
                        mergedJudgeInfo.setMessage(compileResponse.getMessage());
                    }
                }
            }
            if (codeSize == null) {
                codeSize = caseResponse.getCodeSize();
            }
            // 记录单用例执行情况（testCaseName / time / memory / status / orderNo）
            JudgeCaseResult caseResult = new JudgeCaseResult();
            caseResult.setOrderNo(i + 1);
            caseResult.setTestCaseName(judgeCaseList.get(i).getName());
            if (caseJudgeInfo != null) {
                caseResult.setTime(caseJudgeInfo.getTime());
                caseResult.setMemory(caseJudgeInfo.getMemory());
            }
            // 每执行完一个用例立即判题：非 AC 不再执行后续用例
            String actualOutput = caseResponse.getOutputList() != null && !caseResponse.getOutputList().isEmpty()
                    ? caseResponse.getOutputList().get(0) : null;
            if (caseResponse != null && StrUtil.isNotBlank(caseResponse.getMessage())) {
                // 沙箱错误（超时/内存超限/运行错误/非零退出）直接作为用例状态与提交级状态（与原有策略一致）
                caseResult.setStatus(toCaseStatus(caseResponse.getMessage()));
                caseResults.add(caseResult);
                status = caseResponse.getMessage();
                if (i < caseCount - 1) {
                    // 非最后一个用例触发：代码目录尚未清理，兜底清理
                    codeSandbox.cleanupCode(codeDir);
                }
                break;
            }
            String caseStatus = judgeStrategy.judgeCase(judgeCaseList.get(i), actualOutput);
            caseResult.setStatus(toCaseStatus(caseStatus));
            caseResults.add(caseResult);
            if (!JudgeInfoMessageEnum.ACCEPTED.getValue().equals(caseStatus)) {
                status = caseStatus;
                if (i < caseCount - 1) {
                    codeSandbox.cleanupCode(codeDir);
                }
                break;
            }
        }
        RunCaseResult result = new RunCaseResult();
        result.setCaseResults(caseResults);
        result.setJudgeInfo(mergedJudgeInfo == null ? new JudgeInfo() : mergedJudgeInfo);
        result.setCodeSize(codeSize);
        result.setStatus(status);
        return result;
    }

    /**
     * 按语言放宽时间与内存限制的系数（与主流 OJ 对齐）：
     * Java ×2（逐用例调用沙箱，JVM 冷启动与运行开销大）；Python3 ×2（解释执行常数倍差距）；
     * C / C++ 等编译型语言保持原值
     *
     * @param language 提交语言（languageTitle）
     * @return 时间/内存限制放宽系数
     */
    private long getLanguageFactor(String language) {
        if (QuestionSubmitLanguageEnum.JAVA.getLanguageTitle().equals(language)
                || QuestionSubmitLanguageEnum.PYTHON.getLanguageTitle().equals(language)) {
            return 2L;
        }
        return 1L;
    }

    /**
     * 用例状态值转为大写蛇形（与 JudgeInfoMessageEnum 枚举名一致，如 WRONG_ANSWER），
     * 便于前端按统一格式展示；无法识别时保留原值
     */
    private String toCaseStatus(String statusValue) {
        JudgeInfoMessageEnum anEnum = JudgeInfoMessageEnum.getEnumByValue(statusValue);
        return anEnum != null ? anEnum.name() : statusValue;
    }

    /**
     * 从 OSS 下载题目测试点 zip 并解压到本地临时目录，读取所有 *.in 输入文件及对应同名 *.out 输出文件，
     * 构造成用例列表；用例内容读入内存后立即清理临时目录（judge 与 question-service 可跨服务器部署）
     *
     * @param inOutPath OSS 测试点对象名（如 question/uuid.zip）
     * @param questionId 题目 id
     */
    private List<JudgeCase> readJudgeCasesFromPath(String inOutPath, Long questionId) {
        File tmpDir = null;
        try {
            // 下载测试点 zip 到本地临时目录并解压（ZipUtil 内置 zip slip 防护与 GBK 乱码重试）
            tmpDir = Files.createTempDirectory("xoj-testcase").toFile();
            File zipFile = new File(tmpDir, "testcase.zip");
            OSSUtil.downloadFile(inOutPath, OSSEnum.USER, zipFile.getPath());
            ZipUtil.unzip   (zipFile, tmpDir);
            File[] inFiles = tmpDir.listFiles((d, name) -> name.toLowerCase().endsWith(".in"));
            if (inFiles == null || inFiles.length == 0) {
                throw new BusinessException(ErrorCode.NOT_FOUND_ERROR,
                        "题目 " + questionId + " 的测试点目录下不存在 .in 文件: " + inOutPath);
            }
            // 按文件修改时间排序，保持 zip 内测试点的打包顺序
            Arrays.sort(inFiles, Comparator.comparingLong(File::lastModified));
            List<JudgeCase> judgeCaseList = new ArrayList<>();
            for (File inFile : inFiles) {
                String baseName = inFile.getName().substring(0, inFile.getName().lastIndexOf('.'));
                JudgeCase judgeCase = new JudgeCase();
                judgeCase.setName(baseName);
                judgeCase.setInput(readFileContent(inFile));
                // 期望输出：与 .in 同名的 .out 文件
                File outFile = new File(tmpDir, baseName + ".out");
                if (!outFile.exists()) {
                    throw new BusinessException(ErrorCode.NOT_FOUND_ERROR, "测试点缺少输出文件: " + outFile.getName());
                }
                judgeCase.setOutput(readFileContent(outFile));
                judgeCaseList.add(judgeCase);
            }
            return judgeCaseList;
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "创建测试点临时目录失败");
        } finally {
            // 用例内容已读入内存，磁盘临时目录立即清理
            if (tmpDir != null) {
                ZipUtil.deleteDirectory(tmpDir);
            }
        }
    }

    /**
     * 读取测试点文件内容（UTF-8）
     */
    private String readFileContent(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SYSTEM_ERROR, "读取测试点文件失败: " + file.getName());
        }
    }
}
