package com.sparrow.scheduler.sdk;

import com.sparrow.scheduler.sdk.annotation.SchedulerExecutor;
import com.sparrow.scheduler.sdk.annotation.SchedulerTask;
import com.sparrow.scheduler.sdk.config.SchedulerExecutorAutoConfiguration;
import com.sparrow.scheduler.sdk.config.SchedulerExecutorProperties;
import com.sparrow.scheduler.sdk.config.TaskRegistry;

@SchedulerExecutor
public class SparrowSdkStarter {

    public static void main(String[] args) {
        System.out.println("Sparrow Scheduler SDK Started");
    }
}
