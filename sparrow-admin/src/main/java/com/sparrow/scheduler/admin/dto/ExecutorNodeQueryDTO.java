package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import java.io.Serializable;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class ExecutorNodeQueryDTO extends PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long appId;

    private String address;

    private Integer status;
}
