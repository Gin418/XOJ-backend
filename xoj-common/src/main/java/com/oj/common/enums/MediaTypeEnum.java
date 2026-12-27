package com.oj.common.enums;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * @Author Q
 * @Description 媒体文件类型枚举，定义可上传至 OSS 的媒体类型及支持的扩展名、存储目录
 * @Date 2026/12/5
 * @Version 1.0.0
 **/
public enum MediaTypeEnum {

    /** 图片 */
    IMAGE("image", "图片", "jpg", "jpeg", "png", "gif", "webp", "bmp"),

    /** 视频 */
    VIDEO("video", "视频", "mp4", "avi", "mov", "mkv", "webm", "flv", "m4v");

    /** OSS 存储目录 */
    public final String dir;

    /** 类型中文描述 */
    public final String desc;

    /** 支持的扩展名（小写） */
    public final Set<String> allowedExts;

    MediaTypeEnum(String dir, String desc, String... exts) {
        this.dir = dir;
        this.desc = desc;
        this.allowedExts = new HashSet<>(Arrays.asList(exts));
    }

    /**
     * 判断扩展名是否受支持
     *
     * @param ext 文件扩展名（小写）
     */
    public boolean contains(String ext) {
        return allowedExts.contains(ext);
    }
}
