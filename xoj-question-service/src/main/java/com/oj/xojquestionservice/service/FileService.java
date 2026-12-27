package com.oj.xojquestionservice.service;

import org.springframework.web.multipart.MultipartFile;

/**
 * 文件服务
 *
 * @Author Q
 * @Description 接收前端上传的 zip 压缩包
 * @Date 2026/9/27 0:53
 * @Version 1.0.0
 **/
public interface FileService {

    /**
     * 接收前端上传的 zip 压缩包，解压后返回阿里云地址
     *
     * @param file 前端 multipart 上传的 zip 文件
     * @return
     */
    String uploadZipFile(MultipartFile file);

    /**
     * 按 OSS 对象名下载题目测试点并解压到版本化目录（upload/{questionId}/{uuid}/），返回目录路径；
     * 版本目录与 zip 缓存命中时直接复用，不会重复下载解压
     */
    String downloadFile(String rawUrl, Long questionId);

    /**
     * 删除题目的测试点本地缓存（download 下的 zip 与 upload 下的解压目录）
     *
     * @param questionId 题目 id
     */
    void deleteQuestionFiles(Long questionId);
}
