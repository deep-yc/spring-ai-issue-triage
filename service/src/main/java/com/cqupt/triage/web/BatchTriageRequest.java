package com.cqupt.triage.web;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 批量分诊请求。一次最多 50 条，避免单次请求把模型额度打满。 */
public record BatchTriageRequest(
        @NotEmpty(message = "items 不能为空")
        @Size(max = 50, message = "一次最多 50 条")
        @Valid
        List<Item> items
) {
    public record Item(
            @NotBlank(message = "title 不能为空")
            @Size(max = 500, message = "title 太长")
            String title,

            @Size(max = 20000, message = "body 太长")
            String body
    ) {
    }
}
