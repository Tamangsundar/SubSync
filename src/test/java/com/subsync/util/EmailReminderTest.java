package com.subsync.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmailReminderTest {

    @Test
    void reminderTypesMatchExactRules() {
        assertEquals("UPCOMING", EmailReminderScheduler.reminderType(7));
        assertEquals("IMPORTANT", EmailReminderScheduler.reminderType(2));
        assertEquals("URGENT", EmailReminderScheduler.reminderType(1));
        assertEquals("DUE_TODAY", EmailReminderScheduler.reminderType(0));
        assertEquals("OVERDUE", EmailReminderScheduler.reminderType(-1));
        assertEquals(null, EmailReminderScheduler.reminderType(8));
    }

    @Test
    void invalidEmailAddressesAreRejected() {
        assertFalse(EmailService.isValidEmail(null));
        assertFalse(EmailService.isValidEmail("not-an-email"));
        assertFalse(EmailService.isValidEmail("name with space@example.com"));
        assertTrue(EmailService.isValidEmail("student@example.com"));
    }

    @Test
    void invalidEmailReminderDoesNotAttemptSMTP() {
        EmailService service = new EmailService();
        boolean sent = service.sendReminder(new EmailService.ReminderEmail(
                "invalid-email", "Student", "Internet", "Internet",
                1000, java.time.LocalDate.now(), 1, "High", "URGENT"));
        assertFalse(sent);
    }

    @Test
    void dueTodayAndOverdueAreRecurring() {
        assertTrue(EmailReminderScheduler.isRecurringReminder("DUE_TODAY"));
        assertTrue(EmailReminderScheduler.isRecurringReminder("OVERDUE"));
        assertFalse(EmailReminderScheduler.isRecurringReminder("IMPORTANT"));
    }
}
