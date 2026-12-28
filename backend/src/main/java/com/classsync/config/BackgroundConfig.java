package com.classsync.config;

import java.util.Map;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration
@EnableScheduling
public class BackgroundConfig {

    /** Bounded on both sides, so a burst of uploads cannot use up threads, memory or DB connections. */
    @Bean
    ThreadPoolTaskExecutor importExecutor(ClassSyncProperties properties) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("import-");
        executor.setCorePoolSize(properties.imports().threads());
        executor.setMaxPoolSize(properties.imports().threads());
        executor.setQueueCapacity(properties.imports().queueCapacity());
        executor.setTaskDecorator(copyLoggingContext());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(20);
        return executor;
    }

    /** The MDC belongs to one thread. Copying it lets import logs carry the uploading request's ID. */
    private static TaskDecorator copyLoggingContext() {
        return task -> {
            Map<String, String> context = MDC.getCopyOfContextMap();
            return () -> {
                if (context != null) {
                    MDC.setContextMap(context);
                }
                try {
                    task.run();
                } finally {
                    MDC.clear();
                }
            };
        };
    }
}
