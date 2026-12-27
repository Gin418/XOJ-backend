package com.oj.xojquestionservice.task;

import com.oj.common.utils.ZipUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;

/**
 * 测试点版本目录清理任务：测试点每次更新都会解压出新的版本目录（upload/{questionId}/{uuid}），
 * 旧版本目录由本任务兜底删除。判题耗时远小于保留时长，不会误删正在使用的目录；
 * 被清理后下次判题会基于 zip 缓存自动重建
 */
@Component
@Slf4j
public class TestCaseFileCleanupTask {

    /**
     * 解压目录保留时长（ms）：超过 1 小时未访问视为过期
     */
    private static final long EXPIRE_MILLIS = 60 * 60 * 1000L;

    /**
     * 每 30 分钟扫描一次
     */
    @Scheduled(fixedDelay = 30 * 60 * 1000L)
    public void cleanExpiredVersionDirs() {
        File uploadRoot = new File("upload");
        File[] questionDirs = uploadRoot.listFiles(File::isDirectory);
        if (questionDirs == null) {
            return;
        }
        long now = System.currentTimeMillis();
        int cleanedCount = 0;
        for (File questionDir : questionDirs) {
            File[] versionDirs = questionDir.listFiles(File::isDirectory);
            if (versionDirs == null) {
                continue;
            }
            for (File versionDir : versionDirs) {
                if (now - versionDir.lastModified() > EXPIRE_MILLIS) {
                    if (ZipUtil.deleteDirectory(versionDir)) {
                        cleanedCount++;
                    }
                }
            }
        }
        if (cleanedCount > 0) {
            log.info("清理过期测试点目录 {} 个", cleanedCount);
        }
    }
}
