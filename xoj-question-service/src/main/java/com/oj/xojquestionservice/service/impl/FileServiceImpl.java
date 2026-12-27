package com.oj.xojquestionservice.service.impl;

import com.oj.common.common.ErrorCode;
import com.oj.common.enums.OSSEnum;
import com.oj.common.exception.BusinessException;
import com.oj.common.utils.OSSUtil;
import com.oj.common.utils.ZipUtil;
import com.oj.xojquestionservice.service.FileService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 文件服务实现类
 *
 * @Author Q
 * @Description 接收前端上传的 zip 压缩包并解压到指定文件夹
 * @Date 2026/9/27 0:53
 * @Version 1.0.0
 **/
@Service
@Slf4j
public class FileServiceImpl implements FileService {

    private static final String UPLOAD_DIR = "upload";

    private static final String DOWNLOAD_DIR = "download";

    /**
     * 版本目录内的解压完成标记文件：内容为 OSS 对象名，解压完成后最后写入，
     * 标记存在即代表目录完整（重建中途崩溃无标记，下次自动重建）
     */
    private static final String VERSION_MARKER_FILE = ".objectName";

    /**
     * 进程内锁表：同一题目的重建串行，避免并发解压互相覆盖；
     * 跨实例重建同一版本目录内容相同（幂等），可不加分布式锁
     */
    private static final ConcurrentHashMap<Long, Object> LOCKS = new ConcurrentHashMap<>();

    @Override
    public String uploadZipFile(MultipartFile file) {
        // 1. 校验文件
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "上传文件不能为空");
        }
        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || !originalFilename.toLowerCase().endsWith(".zip")) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "仅支持上传 zip 压缩包");
        }

        try {
            String rawUrl = OSSUtil.uploadFile(file, OSSEnum.USER, "question");
            return rawUrl.replace(OSSEnum.USER.rawUrl, "");
        } catch (Exception e) {
            log.error("上传文件到OSS失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "上传文件到OSS失败");
        }

    }

    @Override
    public String downloadFile(String objectName, Long questionId) {
        log.info("下载文件，objectName: {}, questionId: {}", objectName, questionId);
        // 版本化解压目录：upload/{questionId}/{uuid}/，测试点每次上传 OSS 对象名都含新 UUID，天然版本隔离
        File destDir = getDestDir(questionId, objectName);
        // 缓存命中：版本目录存在且带解压完成标记，直接复用（并发只读，无竞态）
        if (isCacheValid(destDir, objectName)) {
            return toRelativePath(destDir);
        }
        // 缓存未命中：同一题目串行重建（跨实例重建同一版本目录内容相同，幂等安全）
        synchronized (getLock(questionId)) {
            // 双重检查：拿到锁后可能已被其他线程重建完成
            if (isCacheValid(destDir, objectName)) {
                return toRelativePath(destDir);
            }
            // 1. 准备 zip 缓存：download/{questionId}-{uuid}.zip 已存在则跳过 OSS 下载；
            //    先下载到临时文件再原子改名，保证解压时读到的永远是完整文件
            File zipFile = getZipFile(questionId, objectName);
            if (!zipFile.exists()) {
                File downloadDir = new File(DOWNLOAD_DIR);
                if (!downloadDir.exists() && !downloadDir.mkdirs()) {
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "创建下载目录失败");
                }
                File tmpFile = new File(zipFile.getPath() + ".tmp");
                OSSUtil.downloadFile(objectName, OSSEnum.USER, tmpFile.getPath());
                try {
                    Files.move(tmpFile.toPath(), zipFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException e) {
                    log.error("测试点缓存文件保存失败", e);
                    throw new BusinessException(ErrorCode.OPERATION_ERROR, "保存测试点文件失败");
                }
            }
            // 2. 解压到版本目录（重建前清掉可能残留的半成品目录；乱码重试由 ZipUtil 处理）
            if (destDir.exists()) {
                ZipUtil.deleteDirectory(destDir);
            }
            if (!destDir.mkdirs() && !destDir.exists()) {
                throw new BusinessException(ErrorCode.OPERATION_ERROR, "创建解压目录失败");
            }
            ZipUtil.unzip(zipFile, destDir);
            // 3. 最后写解压完成标记：此后其他判题请求命中缓存直接复用
            writeMarker(destDir, objectName);
        }
        return toRelativePath(destDir);
    }

    @Override
    public void deleteQuestionFiles(Long questionId) {
        // 删除 zip 下载缓存（download/{questionId}-{uuid}.zip，兼容旧命名 download/{questionId}.zip）
        File downloadDir = new File(DOWNLOAD_DIR);
        File[] zipFiles = downloadDir.listFiles((dir, name) ->
                name.equals(questionId + ".zip") || name.startsWith(questionId + "-") && name.endsWith(".zip"));
        if (zipFiles != null) {
            for (File zipFile : zipFiles) {
                if (!zipFile.delete()) {
                    log.warn("删除题目测试点缓存失败: {}", zipFile.getAbsolutePath());
                }
            }
        }
        // 删除解压目录缓存（upload/{questionId}/ 下全部版本目录）
        File destRoot = new File(UPLOAD_DIR, questionId.toString());
        if (destRoot.exists()) {
            ZipUtil.deleteDirectory(destRoot);
        }
    }

    /**
     * 版本化解压目录：upload/{questionId}/{uuid}/
     */
    private File getDestDir(Long questionId, String objectName) {
        try {
            return new File(new File(UPLOAD_DIR, questionId.toString()), extractFileName(objectName)).getCanonicalFile();
        } catch (IOException e) {
            log.error("解析解压目录失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "创建解压目录失败");
        }
    }

    /**
     * zip 缓存文件：download/{questionId}-{uuid}.zip
     */
    private File getZipFile(Long questionId, String objectName) {
        return new File(DOWNLOAD_DIR, questionId + "-" + extractFileName(objectName));
    }

    /**
     * 提取 OSS 对象名最后一段作为文件名（如 question/uuid.zip → uuid.zip）
     */
    private String extractFileName(String objectName) {
        return objectName.substring(objectName.lastIndexOf('/') + 1);
    }

    /**
     * 版本目录缓存是否有效：目录存在且解压完成标记与当前 OSS 对象名一致
     */
    private boolean isCacheValid(File destDir, String objectName) {
        if (!destDir.exists() || !destDir.isDirectory()) {
            return false;
        }
        File marker = new File(destDir, VERSION_MARKER_FILE);
        if (!marker.exists()) {
            return false;
        }
        try {
            String markedObjectName = new String(Files.readAllBytes(marker.toPath()), StandardCharsets.UTF_8).trim();
            return objectName.equals(markedObjectName);
        } catch (IOException e) {
            log.warn("读取解压完成标记失败，视为缓存失效: {}", marker.getAbsolutePath());
            return false;
        }
    }

    /**
     * 写入解压完成标记（解压完成后最后执行）
     */
    private void writeMarker(File destDir, String objectName) {
        try {
            Files.write(new File(destDir, VERSION_MARKER_FILE).toPath(), objectName.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            log.error("写入解压完成标记失败", e);
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "保存解压完成标记失败");
        }
    }

    /**
     * 返回相对服务运行目录的路径（如 upload/123/uuid）；跨盘符时回退绝对路径
     */
    private String toRelativePath(File destDir) {
        try {
            Path basePath = Paths.get("").toAbsolutePath().normalize();
            return basePath.relativize(destDir.toPath()).toString();
        } catch (IllegalArgumentException e) {
            log.warn("解压目录与运行目录不在同一根路径，返回绝对路径");
            return destDir.getAbsolutePath();
        }
    }

    /**
     * 获取同一题目的重建锁
     */
    private static Object getLock(Long questionId) {
        return LOCKS.computeIfAbsent(questionId, k -> new Object());
    }
}
