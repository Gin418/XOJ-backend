package com.oj.common.utils;

import com.oj.common.common.ErrorCode;
import com.oj.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * zip 解压工具：调用方保证目标目录为空（或已清空），优先按 UTF-8 解压，
 * 文件名出现乱码（Windows 打包的 zip 可能为 GBK 编码）时自动清空目录改用 GBK 重解，
 * 并做 zip slip 路径穿越防护。question-service 与 judge-service 共用
 */
@Slf4j
public class ZipUtil {

    private ZipUtil() {
    }

    /**
     * 将 zip 解压到 destDir（destDir 须为空目录；乱码重试时内部会自动清空重解）
     *
     * @param zipFile zip 文件
     * @param destDir 解压目标目录
     */
    public static void unzip(File zipFile, File destDir) {
        boolean garbled = unzipWithCharset(zipFile, destDir, StandardCharsets.UTF_8);
        if (garbled) {
            log.info("zip 文件名出现乱码，改用 GBK 编码重新解压, file: {}", zipFile.getName());
            deleteDirectory(destDir);
            if (!destDir.mkdirs() && !destDir.exists()) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "创建解压目录失败");
            }
            unzipWithCharset(zipFile, destDir, Charset.forName("GBK"));
        }
    }

    /**
     * 递归删除目录（目录不存在时视为删除成功）
     *
     * @return 是否删除成功
     */
    public static boolean deleteDirectory(File dir) {
        if (!dir.exists()) {
            return true;
        }
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                if (file.isDirectory() && !deleteDirectory(file)) {
                    return false;
                }
                if (!file.delete()) {
                    return false;
                }
            }
        }
        return dir.delete();
    }

    /**
     * 按指定字符集解压，返回是否检测到文件名乱码
     */
    private static boolean unzipWithCharset(File zipFile, File destDir, Charset charset) {
        boolean garbled = false;
        try (InputStream inputStream = new FileInputStream(zipFile);
             ZipInputStream zipInputStream = new ZipInputStream(inputStream, charset)) {
            ZipEntry entry;
            while ((entry = zipInputStream.getNextEntry()) != null) {
                String entryName = entry.getName();
                if (entryName.contains("\uFFFD")) {
                    garbled = true;
                }
                Path targetPath = safeResolve(destDir, entryName);
                if (entry.isDirectory()) {
                    Files.createDirectories(targetPath);
                } else {
                    if (targetPath.getParent() != null) {
                        Files.createDirectories(targetPath.getParent());
                    }
                    Files.copy(zipInputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
                }
                zipInputStream.closeEntry();
            }
        } catch (IOException e) {
            log.error("解压 zip 失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "解压 zip 文件失败");
        }
        return garbled;
    }

    /**
     * 拼接解压目标路径，防止 zip slip 路径穿越攻击
     */
    private static Path safeResolve(File destDir, String entryName) {
        try {
            String destDirCanonicalPath = destDir.getCanonicalPath();
            Path targetPath = Paths.get(destDirCanonicalPath, entryName).normalize();
            if (!targetPath.startsWith(destDirCanonicalPath)) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "压缩包内存在非法路径，已拒绝解压");
            }
            return targetPath;
        } catch (IOException e) {
            log.error("解析压缩包内路径失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "解析压缩包内路径失败");
        }
    }
}
