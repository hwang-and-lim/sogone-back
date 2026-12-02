package org.example.sogone.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** @Scheduled 작업 활성화 (Apple 호출 통계 주기 반영) */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
