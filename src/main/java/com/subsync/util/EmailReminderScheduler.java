package com.subsync.util;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class EmailReminderScheduler {

    public static final ZoneId KATHMANDU_ZONE = ZoneId.of("Asia/Kathmandu");

    private final EmailService emailService;

    public EmailReminderScheduler() {
        this(new EmailService());
    }

    public EmailReminderScheduler(EmailService emailService) {
        this.emailService = emailService;
    }

    public ReminderResult runNow() {
        int sent = 0;
        int failed = 0;
        int skipped = 0;

        try (Connection connection = DBConnection.getConnection()) {
            ensureNotificationTable(connection);

            LocalDate today = LocalDate.now(KATHMANDU_ZONE);
            BillPriorityService priorityService = new BillPriorityService();
            List<BillPriorityService.Bill> activeBills = new ArrayList<>();
            List<RecipientBill> recipients = new ArrayList<>();

            String sql = "SELECT s.sub_id, s.user_id, s.title, s.category, s.amount, s.due_date, s.status, "
                    + "COALESCE(s.item_type,'Subscription') AS item_type, u.fullname, u.email,"
                    + "rs.enabled AS reminders_enabled,rs.reminder_7_days,rs.reminder_3_days,"
                    + "rs.reminder_1_day,rs.reminder_due_today,rs.subscription_reminders,rs.bill_reminders "
                    + "FROM subscriptions s JOIN users u ON u.user_id=s.user_id "
                    + "LEFT JOIN reminder_settings rs ON rs.user_id = u.user_id "
                    + "WHERE LOWER(TRIM(s.status))='active' "
                    + "AND LOWER(TRIM(s.status)) NOT IN ('paid','cancelled','canceled') "
                    + "AND s.status IS NOT NULL AND u.email IS NOT NULL AND u.email<>'' "
                    + "AND u.email_reminders_enabled=TRUE ORDER BY s.sub_id ASC";

            try (PreparedStatement statement = connection.prepareStatement(sql);
                 ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    LocalDate dueDate = result.getDate("due_date").toLocalDate();
                    long remainingDays = ChronoUnit.DAYS.between(today, dueDate);
                    String notificationType = reminderType(remainingDays);
                    if (notificationType == null) continue;

                    String itemType = result.getString("item_type");
                    boolean settingsEnabled = result.getBoolean("reminders_enabled");
                    boolean intervalEnabled = switch (notificationType) {
                        case "UPCOMING" -> result.getBoolean("reminder_7_days");
                        case "IMPORTANT" -> result.getBoolean("reminder_3_days");
                        case "URGENT" -> result.getBoolean("reminder_1_day");
                        case "DUE_TODAY" -> result.getBoolean("reminder_due_today");
                        default -> true;
                    };
                    boolean itemTypeEnabled = "Bill".equalsIgnoreCase(itemType)
                            ? result.getBoolean("bill_reminders")
                            : result.getBoolean("subscription_reminders");
                    if (!settingsEnabled || !intervalEnabled || !itemTypeEnabled) continue;

                    int subId = result.getInt("sub_id");
                    int userId = result.getInt("user_id");
                    String name = result.getString("title");
                    String category = result.getString("category");
                    double amount = result.getDouble("amount");
                    String status = result.getString("status");

                    activeBills.add(new BillPriorityService.Bill(subId, name, category,
                            dueDate, status, amount));
                    recipients.add(new RecipientBill(subId, userId, name, category, amount,
                            dueDate, status, result.getString("fullname"),
                            result.getString("email"), remainingDays, notificationType, itemType));
                }
            }

            java.util.Map<Integer, RecipientBill> recipientMap = new java.util.HashMap<>();
            for (RecipientBill recipient : recipients) recipientMap.put(recipient.subId, recipient);

            for (BillPriorityService.Bill bill : priorityService.prioritize(activeBills)) {
                RecipientBill recipient = recipientMap.get(bill.id());
                if (recipient == null) continue;

                if (!reserveNotification(connection, recipient)) {
                    skipped++;
                    continue;
                }

                try {
                    BillPriorityService.DuePriority priority = priorityService.calculateDuePriority(
                            recipient.dueDate, today);
                    if (!EmailService.isValidEmail(recipient.email)) {
                        recordFailure(connection, recipient, "Invalid recipient email address");
                        failed++;
                        continue;
                    }

                    EmailService.ReminderEmail reminder = new EmailService.ReminderEmail(
                            recipient.email, recipient.fullName, recipient.itemName,
                            recipient.category, recipient.amount, recipient.dueDate,
                            recipient.remainingDays, priority.getLabel(), recipient.notificationType,
                            recipient.itemType);

                    emailService.sendReminder(reminder);
                    recordSuccess(connection, recipient);
                    sent++;
                } catch (Exception e) {
                    String safeMessage = safeErrorMessage(e);
                    recordFailure(connection, recipient, safeMessage);
                    failed++;
                }
            }
        } catch (Exception e) {
            failed++;
            System.err.println("Email reminder database failure: " + safeErrorMessage(e));
        }

        return new ReminderResult(sent, failed, skipped);
    }

    public static String reminderType(long remainingDays) {
        if (remainingDays < 0) return "OVERDUE";
        if (remainingDays == 0) return "DUE_TODAY";
        if (remainingDays == 1) return "URGENT";
        if (remainingDays <= 3) return "IMPORTANT";
        if (remainingDays <= 7) return "UPCOMING";
        return null;
    }

    public static long calculateInitialDelaySeconds() {
        ZonedDateTime now = ZonedDateTime.now(KATHMANDU_ZONE);
        ZonedDateTime nextRun = now.withHour(8).withMinute(0).withSecond(0).withNano(0);
        if (!nextRun.isAfter(now)) nextRun = nextRun.plusDays(1);
        return Math.max(0, java.time.Duration.between(now, nextRun).getSeconds());
    }

    private void ensureNotificationTable(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE users ADD COLUMN IF NOT EXISTS email_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription'")) {
            statement.executeUpdate();
        }
        String sql = "CREATE TABLE IF NOT EXISTS notification_history ("
                + "notification_id BIGINT AUTO_INCREMENT PRIMARY KEY,"
                + "user_id INT NOT NULL,sub_id INT NOT NULL,"
                + "notification_type VARCHAR(30) NOT NULL,due_date DATE NOT NULL,"
                + "email_address VARCHAR(100) NOT NULL,sent_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',"
                + "sent_at TIMESTAMP NULL DEFAULT NULL,attempted_at TIMESTAMP NULL DEFAULT NULL,"
                + "error_details TEXT NULL,item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription',"
                + "UNIQUE KEY uq_reminder (user_id, sub_id, notification_type, due_date),"
                + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,"
                + "FOREIGN KEY (sub_id) REFERENCES subscriptions(sub_id) ON DELETE CASCADE)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "ALTER TABLE notification_history ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription'")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "CREATE TABLE IF NOT EXISTS reminder_settings ("
                + "user_id INT PRIMARY KEY,enabled BOOLEAN NOT NULL DEFAULT TRUE,"
                + "reminder_7_days BOOLEAN NOT NULL DEFAULT TRUE,reminder_3_days BOOLEAN NOT NULL DEFAULT TRUE,"
                + "reminder_1_day BOOLEAN NOT NULL DEFAULT TRUE,reminder_due_today BOOLEAN NOT NULL DEFAULT TRUE,"
                + "subscription_reminders BOOLEAN NOT NULL DEFAULT TRUE,bill_reminders BOOLEAN NOT NULL DEFAULT TRUE,"
                + "updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)")) {
            statement.executeUpdate();
        }
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT IGNORE INTO reminder_settings "
                + "(user_id,enabled,reminder_7_days,reminder_3_days,reminder_1_day,reminder_due_today,subscription_reminders,bill_reminders) "
                + "SELECT user_id,TRUE,TRUE,TRUE,TRUE,TRUE,TRUE,TRUE FROM users")) {
            statement.executeUpdate();
        }
    }

    private boolean reserveNotification(Connection connection, RecipientBill recipient) throws Exception {
        String insert = "INSERT IGNORE INTO notification_history "
                + "(user_id,sub_id,notification_type,due_date,email_address,sent_status,attempted_at,error_details,item_type) "
                + "VALUES (?,?,?,?,?,'PENDING',NOW(),NULL,?)";
        try (PreparedStatement statement = connection.prepareStatement(insert)) {
            statement.setInt(1, recipient.userId);
            statement.setInt(2, recipient.subId);
            statement.setString(3, recipient.notificationType);
            statement.setDate(4, java.sql.Date.valueOf(recipient.dueDate));
            statement.setString(5, recipient.email);
            statement.setString(6, recipient.itemType);
            if (statement.executeUpdate() > 0) return true;
        }

        String query = "SELECT sent_status, attempted_at, sent_at FROM notification_history "
                + "WHERE user_id=? AND sub_id=? AND notification_type=? AND due_date=?";
        try (PreparedStatement statement = connection.prepareStatement(query)) {
            statement.setInt(1, recipient.userId);
            statement.setInt(2, recipient.subId);
            statement.setString(3, recipient.notificationType);
            statement.setDate(4, java.sql.Date.valueOf(recipient.dueDate));
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) return true;
                String status = result.getString("sent_status");
                Timestamp attempted = result.getTimestamp("attempted_at");
                Timestamp sentAt = result.getTimestamp("sent_at");

                if (isRecurringReminder(recipient.notificationType)) {
                    Timestamp lastActivity = sentAt != null ? sentAt : attempted;
                    if ("SUCCESS".equals(status) && lastActivity != null
                            && lastActivity.toInstant().isAfter(Instant.now().minusSeconds(TimeUnit.HOURS.toSeconds(4)))) {
                        return false;
                    }
                    if (lastActivity != null
                            && lastActivity.toInstant().isAfter(Instant.now().minusSeconds(TimeUnit.HOURS.toSeconds(4)))) {
                        return false;
                    }
                } else {
                    if ("SUCCESS".equals(status)) return false;
                    if ("PENDING".equals(status) && attempted != null
                            && attempted.toInstant().isAfter(Instant.now().minusSeconds(1800))) {
                        return false;
                    }
                }

                String retry = "UPDATE notification_history SET sent_status='PENDING', attempted_at=NOW(), "
                        + "sent_at=NULL, error_details=NULL WHERE user_id=? AND sub_id=? "
                        + "AND notification_type=? AND due_date=? AND sent_status<> 'SUCCESS'";
                if (isRecurringReminder(recipient.notificationType)) {
                    retry = "UPDATE notification_history SET sent_status='PENDING', attempted_at=NOW(), "
                            + "sent_at=NULL, error_details=NULL WHERE user_id=? AND sub_id=? "
                            + "AND notification_type=? AND due_date=?";
                }
                try (PreparedStatement update = connection.prepareStatement(retry)) {
                    update.setInt(1, recipient.userId);
                    update.setInt(2, recipient.subId);
                    update.setString(3, recipient.notificationType);
                    update.setDate(4, java.sql.Date.valueOf(recipient.dueDate));
                    return update.executeUpdate() > 0;
                }
            }
        }
    }

    private void recordSuccess(Connection connection, RecipientBill recipient) throws Exception {
        updateStatus(connection, recipient, "SUCCESS", null);
    }

    private void recordFailure(Connection connection, RecipientBill recipient, String error) throws Exception {
        updateStatus(connection, recipient, "FAILED", error);
    }

    private void updateStatus(Connection connection, RecipientBill recipient,
                              String status, String error) throws Exception {
        String sql = "UPDATE notification_history SET sent_status=?, sent_at=?, attempted_at=NOW(), error_details=? "
                + "WHERE user_id=? AND sub_id=? AND notification_type=? AND due_date=?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, status);
            if ("SUCCESS".equals(status)) statement.setTimestamp(2, new Timestamp(System.currentTimeMillis()));
            else statement.setTimestamp(2, null);
            statement.setString(3, error);
            statement.setInt(4, recipient.userId);
            statement.setInt(5, recipient.subId);
            statement.setString(6, recipient.notificationType);
            statement.setDate(7, java.sql.Date.valueOf(recipient.dueDate));
            statement.executeUpdate();
        }
    }

    private static String safeErrorMessage(Exception e) {
        String message = e.getMessage();
        if (message == null) return e.getClass().getSimpleName();
        return message.replaceAll("(?i)(password|passwd|credential|secret)[^,; ]*", "<redacted>");
    }

    public record ReminderResult(int sent, int failed, int skipped) {
    }

    private record RecipientBill(int subId, int userId, String itemName, String category,
                                 double amount, LocalDate dueDate, String status,
                                 String fullName, String email, long remainingDays,
                                 String notificationType, String itemType) {
    }

    public static boolean isRecurringReminder(String notificationType) {
        return "DUE_TODAY".equals(notificationType) || "OVERDUE".equals(notificationType);
    }
}
