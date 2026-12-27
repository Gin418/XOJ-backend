package com.oj.xojuserservice.controller;

import com.oj.common.common.BaseResponse;
import com.oj.common.common.ErrorCode;
import com.oj.common.common.ResultUtils;
import com.oj.common.enums.MediaTypeEnum;
import com.oj.common.enums.OSSEnum;
import com.oj.common.exception.BusinessException;
import com.oj.common.utils.OSSUtil;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * @Author Q
 * @Description TODO
 * @Date 2026/9/28 16:44
 * @Version 1.0.0
 **/
@RestController
@RequestMapping("/file")
public class FileController {

    @PostMapping("/upload")
    public BaseResponse<String> upload(MultipartFile file) throws Exception {
        String rawUrl = OSSUtil.uploadFile(file, OSSEnum.USER, "user");
        return ResultUtils.success(rawUrl);
    }

    /**
     * 上传图片 / 视频到 OSS
     *
     * @param file 前端 multipart 上传的文件（字段名为 file）
     * @param type 媒体类型：image 图片 / video 视频
     * @return OSS 访问地址
     */
    @PostMapping("/upload/media")
    public BaseResponse<String> uploadMedia(@RequestParam("file") MultipartFile file,
                                            @RequestParam("type") String type) throws Exception {
        MediaTypeEnum mediaType;
        try {
            mediaType = MediaTypeEnum.valueOf(type.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "type 仅支持 image / video");
        }
        return ResultUtils.success(OSSUtil.uploadMedia(file, mediaType));
    }

}
