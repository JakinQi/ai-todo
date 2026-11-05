package com.qijx.aitodo.common.config;

import java.time.Clock;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class TaskTimeConfig {
    @Bean
    public Clock taskClock(@Value("${app.tasks.zone-id:Asia/Shanghai}") String zoneId) {
        return Clock.system(ZoneId.of(zoneId));
    }
}
