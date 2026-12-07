package com.example.rbac.module.user.dto;

import lombok.Data;

import javax.validation.constraints.NotEmpty;
import java.util.List;

@Data
public class BatchUserIdsRequest {

    @NotEmpty(message = "请选择用户")
    private List<Integer> ids;
}
