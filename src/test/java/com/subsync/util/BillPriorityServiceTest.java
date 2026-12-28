package com.subsync.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BillPriorityServiceTest {

    private final BillPriorityService service = new BillPriorityService();
    private final LocalDate today = LocalDate.of(2026, 12, 14);

    @Test
    void sameDueDateUsesCategoryPriority() {
        LocalDate due = today.plusDays(5);
        BillPriorityService.Bill electricity = bill(3, "NEA", "Electricity", due, "Active");
        BillPriorityService.Bill education = bill(2, "Tuition", "Education", due, "Active");
        BillPriorityService.Bill internet = bill(1, "Internet", "Internet", due, "Active");

        List<BillPriorityService.Bill> ordered = service.prioritize(List.of(internet, education, electricity));

        assertEquals(List.of(electricity, education, internet), ordered);
    }

    @Test
    void overdueBillAppearsBeforeFutureBill() {
        BillPriorityService.Bill internet = bill(1, "Internet", "Internet", today.minusDays(1), "Active");
        BillPriorityService.Bill electricity = bill(2, "NEA", "Electricity", today.plusDays(5), "Active");

        assertEquals(List.of(internet, electricity), service.prioritize(List.of(electricity, internet)));
    }

    @Test
    void sameDueDateAndCategoryUsesBillId() {
        LocalDate due = today.plusDays(2);
        BillPriorityService.Bill billTen = bill(10, "Internet A", "Internet", due, "Active");
        BillPriorityService.Bill billThree = bill(3, "Internet B", "Internet", due, "Active");

        assertEquals(List.of(billThree, billTen), service.prioritize(List.of(billTen, billThree)));
    }

    @Test
    void paidAndCancelledBillsAreExcluded() {
        BillPriorityService.Bill paid = bill(1, "Paid", "Other", today, "Paid");
        BillPriorityService.Bill cancelled = bill(2, "Cancelled", "Other", today.plusDays(1), "Cancelled");
        BillPriorityService.Bill active = bill(3, "Active", "Other", today.plusDays(2), "Active");

        assertEquals(List.of(active), service.prioritize(List.of(paid, cancelled, active)));
    }

    @Test
    void duePriorityRulesAreCorrect() {
        assertEquals(BillPriorityService.DuePriority.CRITICAL,
                service.calculateDuePriority(today.minusDays(1), today));
        assertEquals(BillPriorityService.DuePriority.CRITICAL,
                service.calculateDuePriority(today, today));
        assertEquals(BillPriorityService.DuePriority.HIGH,
                service.calculateDuePriority(today.plusDays(3), today));
        assertEquals(BillPriorityService.DuePriority.MEDIUM,
                service.calculateDuePriority(today.plusDays(7), today));
        assertEquals(BillPriorityService.DuePriority.LOW,
                service.calculateDuePriority(today.plusDays(8), today));
    }

    @Test
    void categoryPriorityCanBeConfigured() {
        BillPriorityService custom = new BillPriorityService(java.util.Map.of(
                "Internet", 1,
                "Electricity", 2,
                "Education", 3,
                "Other", 4));

        assertEquals(1, custom.calculateCategoryPriority("Internet"));
        assertEquals(4, custom.calculateCategoryPriority("Unknown"));
    }

    private static BillPriorityService.Bill bill(int id, String name, String category,
                                                 LocalDate dueDate, String status) {
        return new BillPriorityService.Bill(id, name, category, dueDate, status, 1000.0);
    }
}
