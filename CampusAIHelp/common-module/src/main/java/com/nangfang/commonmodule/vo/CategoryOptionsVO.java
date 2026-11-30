package com.nangfang.commonmodule.vo;

public class CategoryOptionsVO {
    private Integer id;
    private String name;

    public CategoryOptionsVO() {
    }

    public CategoryOptionsVO(String name, Integer id) {
        this.name = name;
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Integer getId() {
        return id;
    }

    public void setId(Integer id) {
        this.id = id;
    }
}
