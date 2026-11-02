package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.IService;
import com.sparrow.scheduler.admin.entity.AdminBaseEntity;
import java.util.List;

public interface BaseService<T extends AdminBaseEntity> extends IService<T> {

    T getById(Long id);

    IPage<T> page(IPage<T> page, T queryWrapper);

    boolean removeById(Long id);

    boolean removeByIds(List<Long> ids);
}
