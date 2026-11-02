package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = true)
@ToString(callSuper = true)
public class SchedulerTaskLogQueryDTO extends PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long taskId;

    private Integer status;

    private String executorAddress;

    private LocalDateTime startTime;

    private LocalDateTime endTime;
}
