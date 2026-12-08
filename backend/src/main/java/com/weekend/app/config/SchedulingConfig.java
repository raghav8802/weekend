package com.weekend.app.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Background jobs (message sending, reminders, expiry). Switch off with app.jobs.enabled=false. */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
