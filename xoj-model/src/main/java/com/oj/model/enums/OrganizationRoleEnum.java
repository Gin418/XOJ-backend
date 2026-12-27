package com.oj.model.enums;

public enum OrganizationRoleEnum {

    OWNER("owner", "所有者"),
    ADMIN("admin", "管理员"),
    MEMBER("member", "普通成员");

    private final String value;
    private final String description;

    OrganizationRoleEnum(String value, String description) {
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
