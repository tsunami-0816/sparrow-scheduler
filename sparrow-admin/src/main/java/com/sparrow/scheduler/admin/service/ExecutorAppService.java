package com.sparrow.scheduler.admin.service;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.sparrow.scheduler.admin.entity.ExecutorApp;

public interface ExecutorAppService extends BaseService<ExecutorApp> {

    ExecutorApp getByAppId(Long appId);

    ExecutorApp getByAppName(String appName);

    IPage<ExecutorApp> pageByStatus(Integer status, Integer current, Integer size);
}
