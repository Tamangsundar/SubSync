package com.subsync.util;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Date;
import java.util.Locale;
import java.util.Properties;

public class EmailService {

    private static final Properties TOMCAT_SMTP_CONFIG = loadTomcatSmtpConfig();

    public record ReminderEmail(String recipientEmail, String recipientName, String itemName,
                                String category, double amount, LocalDate dueDate,
                                long remainingDays, String priority, String notificationType,
                                String itemType) {
        public ReminderEmail(String recipientEmail, String recipientName, String itemName,
                             String category, double amount, LocalDate dueDate,
                             long remainingDays, String priority, String notificationType) {
            this(recipientEmail, recipientName, itemName, category, amount, dueDate,
                    remainingDays, priority, notificationType, "Subscription");
        }

        public String notificationTypeLabel() {
            String kind = "Bill".equalsIgnoreCase(itemType) ? "bill" : "subscription";
            return switch (notificationType) {
                case "OVERDUE" -> "Overdue " + kind + " reminder";
                case "DUE_TODAY" -> kind.substring(0, 1).toUpperCase() + kind.substring(1) + " due today";
                case "URGENT" -> "Urgent " + kind + " reminder";
                case "IMPORTANT" -> "Important " + kind + " reminder";
                default -> "Upcoming " + kind + " reminder";
            };
        }
    }

    public boolean isConfigured() {
        return !blank(env("SMTP_USERNAME")) && !blank(env("SMTP_APP_PASSWORD"));
    }

    public boolean sendReminder(ReminderEmail email) {
        if (email == null || !isValidEmail(email.recipientEmail())) {
            return false;
        }
        if (!isConfigured()) {
            throw new IllegalStateException("SMTP_USERNAME and SMTP_APP_PASSWORD environment variables are required");
        }

        Properties properties = smtpProperties();

        String username = env("SMTP_USERNAME", "");
        String password = env("SMTP_APP_PASSWORD", "");

        Session session = Session.getInstance(properties, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(username, password);
            }
        });

        try {
            MimeMessage message = new MimeMessage(session);
            String fromAddress = env("SMTP_FROM", username);
            message.setFrom(new InternetAddress(fromAddress, env("SMTP_FROM_NAME", "SubSync")));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(email.recipientEmail(), false));
            message.setSubject(subjectFor(email), "UTF-8");
            message.setSentDate(new Date());
            message.setHeader("X-Auto-Response-Suppress", "All");
            message.setContent(htmlTemplate(email), "text/html; charset=UTF-8");
            message.saveChanges();
            Transport.send(message);
            return true;
        } catch (Exception e) {
            throw new EmailDeliveryException("SMTP delivery failed: " + safeErrorMessage(e), e);
        }
    }

    public boolean sendTestEmail(String recipientEmail, String recipientName) {
        if (!isValidEmail(recipientEmail)) {
            return false;
        }
        if (!isConfigured()) {
            throw new IllegalStateException("SMTP_USERNAME and SMTP_APP_PASSWORD environment variables are required");
        }

        Properties properties = smtpProperties();
        String username = env("SMTP_USERNAME", "");
        String password = env("SMTP_APP_PASSWORD", "");

        Session session = Session.getInstance(properties, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(username, password);
            }
        });

        try {
            MimeMessage message = new MimeMessage(session);
            String fromAddress = env("SMTP_FROM", username);
            message.setFrom(new InternetAddress(fromAddress, env("SMTP_FROM_NAME", "SubSync")));
            message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(recipientEmail, false));
            message.setSubject("SubSync Gmail SMTP test", "UTF-8");
            message.setSentDate(new Date());
            message.setContent(
                    "<!DOCTYPE html><html><body style='font-family:Arial,sans-serif'>"
                    + "<h2 style='color:#312e81'>SubSync Gmail SMTP test</h2>"
                    + "<p>Hello " + escape(recipientName) + ",</p>"
                    + "<p>This test confirms that SubSync can send email reminders through your Gmail SMTP account.</p>"
                    + "<p style='color:#64748b'>Sent by SubSync.</p></body></html>",
                    "text/html; charset=UTF-8");
            message.saveChanges();
            Transport.send(message);
            return true;
        } catch (Exception e) {
            throw new EmailDeliveryException("SMTP delivery failed: " + safeErrorMessage(e), e);
        }
    }

    public String configurationSummary() {
        String host = env("SMTP_HOST", "smtp.gmail.com");
        String port = env("SMTP_PORT", "587");
        boolean ssl = Boolean.parseBoolean(env("SMTP_SSL", "false"));
        return host + ":" + port + " (" + (ssl ? "SSL" : "STARTTLS") + ")";
    }

    public static boolean isValidEmail(String email) {
        if (email == null) return false;
        String value = email.trim();
        if (value.length() > 100 || value.indexOf(' ') >= 0) return false;
        try {
            InternetAddress address = new InternetAddress(value, true);
            return address.getAddress().equalsIgnoreCase(value);
        } catch (Exception e) {
            return false;
        }
    }

    private static String subjectFor(ReminderEmail email) {
        String kind = "Bill".equalsIgnoreCase(email.itemType()) ? "bill" : "subscription";
        return switch (email.notificationType()) {
            case "OVERDUE" -> "Overdue " + kind + ": " + email.itemName() + " requires attention";
            case "DUE_TODAY" -> kind.substring(0, 1).toUpperCase() + kind.substring(1) + " due today: " + email.itemName();
            case "URGENT" -> "Urgent " + kind + ": " + email.itemName() + " is due tomorrow";
            case "IMPORTANT" -> "Reminder: " + email.itemName() + " " + kind + " is due in 3 days";
            default -> "Upcoming " + kind + ": " + email.itemName() + " is due in 7 days";
        };
    }

    private static String htmlTemplate(ReminderEmail email) {
        String remainingText = remainingText(email.remainingDays());
        String baseUrl = env("APP_BASE_URL", "http://localhost:8080/SubSync").replaceAll("/$", "");
        String dashboardUrl = baseUrl + "/index.html";

        return "<!DOCTYPE html><html><body style='margin:0;background:#f1f5f9;font-family:Arial,sans-serif'>"
                + "<table width='100%' cellpadding='0' cellspacing='0' style='background:#f1f5f9;padding:24px'>"
                + "<tr><td align='center'><table width='600' cellpadding='0' cellspacing='0' style='max-width:600px;width:100%;background:#fff;border-radius:16px;overflow:hidden'>"
                + "<tr><td style='background:#312e81;padding:20px 24px;color:#fff;font-size:22px;font-weight:bold'>SubSync</td></tr>"
                + "<tr><td style='padding:28px 24px'>"
                + "<p style='margin-top:0;color:#475569'>Hello " + escape(email.recipientName()) + ",</p>"
                + "<h2 style='margin:0 0 16px;color:#1e293b'>" + escape(email.notificationTypeLabel()) + "</h2>"
                + "<table width='100%' cellpadding='10' cellspacing='0' style='border-collapse:collapse;border:1px solid #e2e8f0'>"
                + row("Type", email.itemType())
                + row("Bill / subscription", email.itemName())
                + row("Category", email.category())
                + row("Amount", "Rs. " + String.format(Locale.US, "%,.2f", email.amount()))
                + row("Due date", email.dueDate().toString())
                + row("Status", remainingText)
                + row("Priority", email.priority())
                + "</table><p style='margin:20px 0 0;color:#475569;line-height:1.6'>"
                + "Payment instruction: please complete the payment through eSewa or Khalti, or mark the commitment as paid from the SubSync dashboard before the due date."
                + "</p><div style='text-align:center;margin-top:24px'>"
                + "<a href='" + escapeAttribute(dashboardUrl) + "' style='display:inline-block;background:#4f46e5;color:#fff;text-decoration:none;padding:12px 20px;border-radius:8px;font-weight:bold'>Open SubSync Dashboard</a>"
                + "</div></td></tr><tr><td style='padding:16px 24px;background:#f8fafc;color:#64748b;font-size:12px'>This is an automatic reminder from SubSync.</td></tr>"
                + "</table></td></tr></table></body></html>";
    }

    private static String row(String label, String value) {
        return "<tr><td style='border-bottom:1px solid #e2e8f0;color:#64748b;width:35%'>"
                + escape(label) + "</td><td style='border-bottom:1px solid #e2e8f0;color:#1e293b;font-weight:bold'>"
                + escape(value) + "</td></tr>";
    }

    private static String remainingText(long remainingDays) {
        if (remainingDays < 0) {
            long overdue = Math.abs(remainingDays);
            return overdue + " day" + (overdue == 1 ? "" : "s") + " overdue";
        }
        if (remainingDays == 0) return "Due today";
        return remainingDays + " day" + (remainingDays == 1 ? "" : "s") + " remaining";
    }

    private static String env(String name, String fallback) {
        String propertyName = name.toLowerCase(Locale.ROOT).replace('_', '.');
        String value = System.getProperty("subsync." + propertyName);
        if (blank(value)) value = TOMCAT_SMTP_CONFIG.getProperty(propertyName);
        if (blank(value)) value = System.getenv(name);
        return blank(value) ? fallback : value.trim();
    }

    private static String env(String name) {
        return env(name, "");
    }

    private static boolean blank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String escapeAttribute(String value) {
        return escape(value);
    }

    private static String safeErrorMessage(Exception e) {
        String message = e.getMessage();
        if (message == null) return e.getClass().getSimpleName();
        return message.replaceAll("(?i)(password|passwd|credential|secret)[^,; ]*", "<redacted>");
    }

    private static Properties smtpProperties() {
        Properties properties = new Properties();
        properties.put("mail.smtp.host", env("SMTP_HOST", "smtp.gmail.com"));
        properties.put("mail.smtp.port", env("SMTP_PORT", "587"));
        properties.put("mail.smtp.auth", "true");

        boolean ssl = Boolean.parseBoolean(env("SMTP_SSL", "false"));
        if (ssl) {
            properties.put("mail.smtp.ssl.enable", "true");
            properties.put("mail.smtp.socketFactory.port", env("SMTP_PORT", "465"));
            properties.put("mail.smtp.socketFactory.class", "javax.net.ssl.SSLSocketFactory");
        } else {
            properties.put("mail.smtp.starttls.enable", "true");
            properties.put("mail.smtp.starttls.required", "true");
        }

        properties.put("mail.smtp.connectiontimeout", env("SMTP_CONNECTION_TIMEOUT", "10000"));
        properties.put("mail.smtp.timeout", env("SMTP_READ_TIMEOUT", "10000"));
        return properties;
    }

    private static Properties loadTomcatSmtpConfig() {
        Properties properties = new Properties();
        String catalinaBase = System.getProperty("catalina.base");
        if (blank(catalinaBase)) return properties;

        Path configPath = Path.of(catalinaBase, "conf", "subsync-smtp.properties");
        if (!Files.isRegularFile(configPath)) return properties;
        try (InputStream input = Files.newInputStream(configPath)) {
            properties.load(input);
            return properties;
        } catch (IOException e) {
            throw new ExceptionInInitializerError("Unable to load SubSync SMTP configuration: " + e.getMessage());
        }
    }

    public static class EmailDeliveryException extends RuntimeException {
        public EmailDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
