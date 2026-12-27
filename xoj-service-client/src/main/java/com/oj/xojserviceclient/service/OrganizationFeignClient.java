package com.oj.xojserviceclient.service;

import com.oj.model.entity.Organization;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 组织服务内部接口（仅服务间调用，不对外）
 */
@FeignClient(name = "xoj-organization-service", path = "/organization/inner")
public interface OrganizationFeignClient {

    /**
     * 根据组织 id 查询组织信息
     */
    @PostMapping("/get")
    Organization getOrganizationById(@RequestParam("organizationId") long organizationId);

    /**
     * 查询用户是否已加入组织
     */
    @PostMapping("/join/status")
    boolean hasJoined(@RequestParam("organizationId") long organizationId,
                      @RequestParam("userId") long userId);

    /**
     * 查询用户是否拥有组织管理权限（所有者或管理员）
     */
    @PostMapping("/admin/permission")
    boolean hasAdminPermission(@RequestParam("organizationId") long organizationId,
                               @RequestParam("userId") long userId);
}
