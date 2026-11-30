package com.nangfang.commonmodule.vo;

import java.time.LocalDateTime;

public class CategoryVO {
    private Integer id;
    private String name;
    private Integer parentId;
    private Integer sort;
    private Integer status;
    private LocalDateTime createTime;

    public CategoryVO() {
    }

    public CategoryVO(Integer id, String name, Integer parentId, Integer sort, Integer status, LocalDateTime createTime) {
        this.id = id;
        this.name = name;
        this.parentId = parentId;
        this.sort = sort;
        this.status = status;
        this.createTime = createTime;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getParentId() {
        return parentId;
    }

    public void setParentId(Integer parentId) {
        this.parentId = parentId;
    }

    public Integer getSort() {
        return sort;
    }

    public void setSort(Integer sort) {
        this.sort = sort;
    }

    public Integer getStatus() {
        return status;
    }

    public void setStatus(Integer status) {
        this.status = status;
    }

    public LocalDateTime getCreateTime() {
        return createTime;
    }

    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }
}
