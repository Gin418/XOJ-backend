package com.oj.xojorganizationservice.controller.inner;

import com.oj.model.entity.Organization;
import com.oj.xojorganizationservice.service.OrganizationService;
import com.oj.xojorganizationservice.service.UserOrganizationService;
import com.oj.xojserviceclient.service.OrganizationFeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.annotation.Resource;

/**
 * 该服务仅内部调用，不是给前端的
 */
@RestController
@RequestMapping("/inner")
public class OrganizationInnerController implements OrganizationFeignClient {

    @Resource
    private OrganizationService organizationService;

    @Resource
    private UserOrganizationService userOrganizationService;

    @PostMapping("/get")
    @Override
    public Organization getOrganizationById(@RequestParam("organizationId") long organizationId) {
        return organizationService.getById(organizationId);
    }

    @PostMapping("/join/status")
    @Override
    public boolean hasJoined(@RequestParam("organizationId") long organizationId,
                             @RequestParam("userId") long userId) {
        return userOrganizationService.hasJoined(organizationId, userId);
    }

    @PostMapping("/admin/permission")
    @Override
    public boolean hasAdminPermission(@RequestParam("organizationId") long organizationId,
                                      @RequestParam("userId") long userId) {
        return userOrganizationService.hasAdminPermission(organizationId, userId);
    }
}
