package com.qtz.airporteast2.alert.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "alert.module")
public class AlertModuleProperties {

    private boolean enabled = true;
    private Scheduler scheduler = new Scheduler();
    private Notification notification = new Notification();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public Scheduler getScheduler() {
        return scheduler;
    }

    public void setScheduler(Scheduler scheduler) {
        this.scheduler = scheduler == null ? new Scheduler() : scheduler;
    }

    public Notification getNotification() {
        return notification;
    }

    public void setNotification(Notification notification) {
        this.notification = notification == null ? new Notification() : notification;
    }

    public static class Scheduler {
        private long fixedDelayMs = 43200000L;
        private long initialDelayMs = 10000L;

        public long getFixedDelayMs() {
            return fixedDelayMs;
        }

        public void setFixedDelayMs(long fixedDelayMs) {
            this.fixedDelayMs = fixedDelayMs;
        }

        public long getInitialDelayMs() {
            return initialDelayMs;
        }

        public void setInitialDelayMs(long initialDelayMs) {
            this.initialDelayMs = initialDelayMs;
        }
    }

    public static class Notification {
        private long cooldownMs = 60000L;
        private int smsSendParallelism = 4;
        private int smsSendQueueCapacity = 100;

        public long getCooldownMs() {
            return cooldownMs;
        }

        public void setCooldownMs(long cooldownMs) {
            this.cooldownMs = cooldownMs;
        }

        public int getSmsSendParallelism() {
            return smsSendParallelism;
        }

        public void setSmsSendParallelism(int smsSendParallelism) {
            this.smsSendParallelism = smsSendParallelism;
        }

        public int getSmsSendQueueCapacity() {
            return smsSendQueueCapacity;
        }

        public void setSmsSendQueueCapacity(int smsSendQueueCapacity) {
            this.smsSendQueueCapacity = smsSendQueueCapacity;
        }
    }
}
