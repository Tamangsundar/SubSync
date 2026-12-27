package com.subsync.util;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;

@WebListener
public class EmailReminderSchedulerListener implements ServletContextListener {

    private static final AtomicReference<ScheduledExecutorService> SCHEDULER = new AtomicReference<>();
    private static final AtomicBoolean RUNNING = new AtomicBoolean(false);
    private static final Logger LOGGER = Logger.getLogger(EmailReminderSchedulerListener.class.getName());

    @Override
    public void contextInitialized(ServletContextEvent event) {
        ScheduledExecutorService executor = SCHEDULER.get();
        if (executor != null && !executor.isShutdown()) return;

        ScheduledExecutorService newExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "subsync-email-reminder");
            thread.setDaemon(true);
            return thread;
        });

        if (!SCHEDULER.compareAndSet(executor, newExecutor)) {
            newExecutor.shutdownNow();
            return;
       }

        EmailReminderScheduler scheduler = new EmailReminderScheduler();
        long initialDelay = EmailReminderScheduler.calculateInitialDelaySeconds();
        newExecutor.scheduleAtFixedRate(() -> {
            if (!RUNNING.compareAndSet(false, true)) {
                LOGGER.warning("Skipped overlapping SubSync reminder execution");
                return;
            }
            try {
                EmailReminderScheduler.ReminderResult result = scheduler.runNow();
                LOGGER.info("SubSync email reminders: sent=" + result.sent()
                        + ", failed=" + result.failed() + ", skipped=" + result.skipped());
            } catch (Throwable e) {
                LOGGER.log(Level.SEVERE, "SubSync email reminder scheduler failed", e);
            } finally {
                RUNNING.set(false);
            }
        }, initialDelay, TimeUnit.DAYS.toSeconds(1), TimeUnit.SECONDS);

        LOGGER.info("SubSync email reminder scheduler started. First run in "
                + initialDelay + " seconds (Asia/Kathmandu 8:00 AM).");
    }

    @Override
    public void contextDestroyed(ServletContextEvent event) {
        ScheduledExecutorService executor = SCHEDULER.getAndSet(null);
        if (executor != null) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                RUNNING.set(false);
                LOGGER.info("SubSync email reminder scheduler stopped.");
            }
        }
    }
}
