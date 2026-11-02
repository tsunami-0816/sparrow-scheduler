package com.sparrow.scheduler.admin.dto;

import lombok.Data;
import java.io.Serializable;

@Data
public class PageQuery implements Serializable {

    private static final long serialVersionUID = 1L;

    private Integer current = 1;

    private Integer size = 10;
}
