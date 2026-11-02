package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.sparrow.scheduler.admin.entity.ExecutorApp;
import com.sparrow.scheduler.admin.mapper.ExecutorAppMapper;
import com.sparrow.scheduler.admin.service.ExecutorAppService;
import com.sparrow.scheduler.common.exception.BusinessException;
import org.springframework.stereotype.Service;

@Service
public class ExecutorAppServiceImpl extends BaseServiceImpl<ExecutorAppMapper, ExecutorApp> implements ExecutorAppService {

    @Override
    public ExecutorApp getByAppId(Long appId) {
        ExecutorApp app = baseMapper.selectById(appId);
        if (app == null) {
            throw new BusinessException("执行器应用不存在");
        }
        return app;
    }

    @Override
    public ExecutorApp getByAppName(String appName) {
        LambdaQueryWrapper<ExecutorApp> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorApp::getAppName, appName);
        return baseMapper.selectOne(wrapper);
    }

    @Override
    public IPage<ExecutorApp> pageByStatus(Integer status, Integer current, Integer size) {
        Page<ExecutorApp> page = new Page<>(current, size);
        LambdaQueryWrapper<ExecutorApp> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExecutorApp::getStatus, status);
        wrapper.orderByDesc(ExecutorApp::getCreateTime);
        return baseMapper.selectPage(page, wrapper);
    }

    @Override
    protected void buildQueryWrapper(LambdaQueryWrapper<ExecutorApp> wrapper, ExecutorApp queryWrapper) {
        if (queryWrapper.getAppName() != null && !queryWrapper.getAppName().isEmpty()) {
            wrapper.like(ExecutorApp::getAppName, queryWrapper.getAppName());
        }
        if (queryWrapper.getStatus() != null) {
            wrapper.eq(ExecutorApp::getStatus, queryWrapper.getStatus());
        }
        wrapper.orderByDesc(ExecutorApp::getCreateTime);
    }
}
