package com.sparrow.scheduler.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.sparrow.scheduler.admin.entity.AdminBaseEntity;
import com.sparrow.scheduler.admin.service.BaseService;
import java.util.List;

public abstract class BaseServiceImpl<M extends BaseMapper<T>, T extends AdminBaseEntity> extends ServiceImpl<M, T> implements BaseService<T> {

    @Override
    public T getById(Long id) {
        return super.getById(id);
    }

    @Override
    public IPage<T> page(IPage<T> page, T queryWrapper) {
        LambdaQueryWrapper<T> wrapper = new LambdaQueryWrapper<>();
        if (queryWrapper != null) {
            buildQueryWrapper(wrapper, queryWrapper);
        }
        return super.page(page, wrapper);
    }

    @Override
    public boolean removeById(Long id) {
        return super.removeById(id);
    }

    @Override
    public boolean removeByIds(List<Long> ids) {
        return super.removeByIds(ids);
    }

    protected abstract void buildQueryWrapper(LambdaQueryWrapper<T> wrapper, T queryWrapper);
}
