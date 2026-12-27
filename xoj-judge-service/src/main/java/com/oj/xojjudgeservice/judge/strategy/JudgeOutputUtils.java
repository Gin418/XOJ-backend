package com.oj.xojjudgeservice.judge.strategy;

/**
 * 判题输出归一化工具：供各判题策略共用，保证空白/换行处理规则一致
 */
public final class JudgeOutputUtils {

    private JudgeOutputUtils() {
    }

    /**
     * 归一化输出：统一换行符、逐行去掉行尾空白、去掉末尾空行，忽略平台差异与行尾空格；
     * 未产生输出（null）归一化为空字符串
     *
     * @param str
     * @return
     */
    public static String normalizeOutput(String str) {
        if (str == null) {
            return "";
        }
        // 统一换行符：\r\n / \r -> \n
        String normalized = str.replace("\r\n", "\n").replace('\r', '\n');
        // 逐行去掉行尾空白
        String[] lines = normalized.split("\n", -1);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) {
                sb.append("\n");
            }
            sb.append(lines[i].replaceAll("[ \\t]+$", ""));
        }
        // 去掉末尾空行
        String result = sb.toString();
        int end = result.length();
        while (end > 0 && result.charAt(end - 1) == '\n') {
            end--;
        }
        return result.substring(0, end);
    }

    /**
     * 压缩连续空白为单空格并去掉首尾空白（忽略空白差异比对用）
     *
     * @param str
     * @return
     */
    public static String compressWhitespace(String str) {
        return str.replaceAll("\\s+", " ").trim();
    }
}
