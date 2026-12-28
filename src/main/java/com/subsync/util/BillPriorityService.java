package com.subsync.util;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

public class BillPriorityService {

    public enum DuePriority {
        CRITICAL(1, "Critical"),
        HIGH(2, "High"),
        MEDIUM(3, "Medium"),
        LOW(4, "Low");

        private final int level;
        private final String label;

        DuePriority(int level, String label) {
            this.level = level;
            this.label = label;
        }

        public int getLevel() { return level; }
        public String getLabel() { return label; }
    }

    public record Bill(int id, String name, String category, LocalDate dueDate,
                       String status, double amount) {
    }

    private final Map<String, Integer> categoryPriorities;

    public BillPriorityService() {
        this(defaultCategoryPriorities());
    }

    public BillPriorityService(Map<String, Integer> categoryPriorities) {
        this.categoryPriorities = new HashMap<>();
        if (categoryPriorities != null) {
            categoryPriorities.forEach((key, value) ->
                    this.categoryPriorities.put(normalizeCategory(key), value));
        }

        putCategoryIfMissing("Electricity", 1);
        putCategoryIfMissing("Education", 2);
        putCategoryIfMissing("Internet", 3);
        putCategoryIfMissing("Other", 4);
    }

    public static Map<String, Integer> defaultCategoryPriorities() {
        Map<String, Integer> priorities = new HashMap<>();
        priorities.put("Electricity", 1);
        priorities.put("Education", 2);
        priorities.put("Internet", 3);
        priorities.put("Other", 4);
        return priorities;
    }

    private void putCategoryIfMissing(String category, int priority) {
        categoryPriorities.putIfAbsent(normalizeCategory(category), priority);
    }

    public DuePriority calculateDuePriority(LocalDate dueDate) {
        return calculateDuePriority(dueDate, LocalDate.now());
    }

    public DuePriority calculateDuePriority(LocalDate dueDate, LocalDate referenceDate) {
        if (dueDate == null) return DuePriority.LOW;
        long remainingDays = ChronoUnit.DAYS.between(referenceDate, dueDate);
        if (remainingDays <= 0) return DuePriority.CRITICAL;
        if (remainingDays <= 3) return DuePriority.HIGH;
        if (remainingDays <= 7) return DuePriority.MEDIUM;
        return DuePriority.LOW;
    }

    public int calculateCategoryPriority(String category) {
        if (category == null || category.trim().isEmpty()) {
            return categoryPriorities.getOrDefault("other", 4);
        }
        return categoryPriorities.getOrDefault(normalizeCategory(category), 4);
    }

    public long calculateRemainingDays(LocalDate dueDate) {
        return calculateRemainingDays(dueDate, LocalDate.now());
    }

    public long calculateRemainingDays(LocalDate dueDate, LocalDate referenceDate) {
        if (dueDate == null) return 0;
        return ChronoUnit.DAYS.between(referenceDate, dueDate);
    }

    public boolean isPending(Bill bill) {
        if (bill == null || bill.status() == null) return false;
        String status = normalizeStatus(bill.status());
        return !"paid".equals(status)
                && !"cancelled".equals(status)
                && !"canceled".equals(status)
                && !"paused".equals(status);
    }

    public List<Bill> prioritize(Collection<Bill> bills) {
        PriorityQueue<Bill> queue = createPriorityQueue(bills);
        java.util.ArrayList<Bill> ordered = new java.util.ArrayList<>(queue.size());
        while (!queue.isEmpty()) ordered.add(queue.poll());
        return ordered;
    }

    public PriorityQueue<Bill> createPriorityQueue(Collection<Bill> bills) {
        PriorityQueue<Bill> queue = new PriorityQueue<>(billComparator());
        if (bills != null) {
            for (Bill bill : bills) {
                if (isPending(bill)) queue.add(bill);
            }
        }
        return queue;
    }

    public Comparator<Bill> billComparator() {
        return Comparator
                .comparing(Bill::dueDate)
                .thenComparingInt(bill -> calculateCategoryPriority(bill.category()))
                .thenComparingInt(Bill::id);
    }

    public Map<String, Integer> getCategoryPriorities() {
        return Map.copyOf(categoryPriorities);
    }

    private static String normalizeCategory(String category) {
        return category.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private static String normalizeStatus(String status) {
        return status.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
