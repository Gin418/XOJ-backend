package com.oj.common.utils;

import com.aliyun.oss.ClientBuilderConfiguration;
import com.aliyun.oss.ClientException;
import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import com.aliyun.oss.OSSException;
import com.aliyun.oss.common.auth.DefaultCredentialProvider;
import com.aliyun.oss.common.comm.SignVersion;
import com.aliyun.oss.model.GetObjectRequest;
import com.aliyun.oss.model.PutObjectRequest;
import com.aliyun.oss.model.PutObjectResult;
import com.oj.common.common.ErrorCode;
import com.oj.common.enums.MediaTypeEnum;
import com.oj.common.enums.OSSEnum;
import com.oj.common.exception.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.util.UUID;

/**
 * @Author Q
 * @Description OSS 文件上传下载工具，访问凭证等配置从 application.yml 的 oss.* 读取
 * @Date 2026/9/28 16:51
 * @Version 1.0.0
 **/
@Component
public class OSSUtil {

    @Value("${aliyun.access-key-id}")
    private String accessKeyId;

    @Value("${aliyun.access-key-secret}")
    private String accessKeySecret;

    @Value("${aliyun.oss-endpoint}")
    private String endpoint;

    @Value("${aliyun.oss-region}")
    private String region;

    private static OSS ossClient;

    @PostConstruct
    public void init() {
        // 创建凭证提供者
        DefaultCredentialProvider provider = new DefaultCredentialProvider(accessKeyId, accessKeySecret);

        // 配置客户端参数
        ClientBuilderConfiguration clientBuilderConfiguration = new ClientBuilderConfiguration();
        // 显式声明使用V4签名算法
        clientBuilderConfiguration.setSignatureVersion(SignVersion.V4);
        ossClient = OSSClientBuilder.create()
                .endpoint(endpoint)
                .credentialsProvider(provider)
                .clientConfiguration(clientBuilderConfiguration)
                .region(region)
                .build();
    }


    public static String uploadFile(MultipartFile file, OSSEnum ossEnum, String objectName) throws Exception {
        try {
            String name = file.getOriginalFilename();
            String ext = name.substring(name.lastIndexOf(".") + 1).toLowerCase();
            objectName = objectName + "/" + UUID.randomUUID() + "." + ext;
            PutObjectRequest putObjectRequest = new PutObjectRequest(ossEnum.bucketName, objectName, new ByteArrayInputStream(file.getBytes()));
            PutObjectResult putObjectResult = ossClient.putObject(putObjectRequest);
            putObjectResult.getVersionId();
        } catch (OSSException oe) {
            System.out.println("Caught an OSSException, which means your request made it to OSS, "
                    + "but was rejected with an error response for some reason.");
            System.out.println("Error Message:" + oe.getErrorMessage());
            System.out.println("Error Code:" + oe.getErrorCode());
            System.out.println("Request ID:" + oe.getRequestId());
            System.out.println("Host ID:" + oe.getHostId());
            throw new RuntimeException("上传文件到OSS失败: " + oe.getErrorCode() + " " + oe.getErrorMessage(), oe);
        } catch (ClientException ce) {
            System.out.println("Caught an ClientException, which means the client encountered "
                    + "a serious internal problem while trying to communicate with OSS, "
                    + "such as not being able to access the network.");
            System.out.println("Error Message:" + ce.getMessage());
            throw new RuntimeException("上传文件到OSS失败(网络异常)", ce);
        }
        return ossEnum.rawUrl + objectName;
    }

    /**
     * 上传图片 / 视频到 OSS，按媒体类型分目录存储，上传前校验文件扩展名
     *
     * @param file      前端 multipart 上传的文件
     * @param mediaType 媒体类型（IMAGE 图片 / VIDEO 视频）
     * @return OSS 访问地址
     */
    public static String uploadMedia(MultipartFile file, MediaTypeEnum mediaType) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "上传文件不能为空");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.contains(".")) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "文件名缺少扩展名");
        }
        String ext = name.substring(name.lastIndexOf(".") + 1).toLowerCase();
        if (!mediaType.contains(ext)) {
            throw new BusinessException(ErrorCode.PARAMS_ERROR, "不支持的" + mediaType.desc + "格式: " + ext);
        }
        return uploadFile(file, OSSEnum.USER, mediaType.dir);
    }

    public static void downloadFile(String objectName, OSSEnum ossEnum, String filePath) {
        try {
            ossClient.getObject(new GetObjectRequest(ossEnum.bucketName, objectName), new File(filePath));
        } catch (OSSException oe) {
            System.out.println("Caught an OSSException, which means your request made it to OSS, "
                    + "but was rejected with an error response for some reason.");
            System.out.println("Error Message:" + oe.getErrorMessage());
            System.out.println("Error Code:" + oe.getErrorCode());
            System.out.println("Request ID:" + oe.getRequestId());
            System.out.println("Host ID:" + oe.getHostId());
            throw new RuntimeException("下载文件失败: " + oe.getErrorCode() + " " + oe.getErrorMessage(), oe);
        } catch (ClientException ce) {
            System.out.println("Caught an ClientException, which means the client encountered "
                    + "a serious internal problem while trying to communicate with OSS, "
                    + "such as not being able to access the network.");
            System.out.println("Error Message:" + ce.getMessage());
            throw new RuntimeException("下载文件失败(网络异常)", ce);
        }
    }
}
