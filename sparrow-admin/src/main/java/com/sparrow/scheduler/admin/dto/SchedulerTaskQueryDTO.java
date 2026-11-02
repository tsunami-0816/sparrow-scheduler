package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import java.io.Serializable;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class SchedulerTaskQueryDTO extends PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    private String taskName;

    private String taskType;

    private Integer status;

    private Long executorAppId;
}
