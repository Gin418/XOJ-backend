package com.oj.model.enums;

public enum OrganizationApplyStatusEnum {

    PENDING("pending", "待审核"),
    APPROVED("approved", "已同意"),
    REJECTED("rejected", "已拒绝");

    private final String value;
    private final String description;

    OrganizationApplyStatusEnum(String value, String description) {
        this.value = value;
        this.description = description;
    }

    public String getValue() {
        return value;
    }

    public String getDescription() {
        return description;
    }
}
