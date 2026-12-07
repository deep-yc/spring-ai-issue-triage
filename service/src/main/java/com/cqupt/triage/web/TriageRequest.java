package com.cqupt.triage.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TriageRequest(
        @NotBlank(message = "title 不能为空")
        @Size(max = 500, message = "title 太长")
        String title,

        @Size(max = 20000, message = "body 太长")
        String body
) {
}
