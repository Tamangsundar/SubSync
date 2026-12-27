package com.subsync.model;

import java.time.LocalDate;

public class Bill {
    private int billId;
    private int userId;
    private String billName;
    private String category;
    private String providerName;
    private String customerId;
    private double amount;
    private LocalDate billingDate;
    private LocalDate dueDate;
    private String description;
    private String paymentStatus;

    public Bill() {}

    public Bill(int billId, int userId, String billName, String category, String providerName,
                String customerId, double amount, LocalDate billingDate, LocalDate dueDate,
                String description, String paymentStatus) {
        this.billId = billId;
        this.userId = userId;
        this.billName = billName;
        this.category = category;
        this.providerName = providerName;
        this.customerId = customerId;
        this.amount = amount;
        this.billingDate = billingDate;
        this.dueDate = dueDate;
        this.description = description;
        this.paymentStatus = paymentStatus;
    }

    public int getBillId() { return billId; }
    public void setBillId(int billId) { this.billId = billId; }
    public int getUserId() { return userId; }
    public void setUserId(int userId) { this.userId = userId; }
    public String getBillName() { return billName; }
    public void setBillName(String billName) { this.billName = billName; }
    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }
    public String getProviderName() { return providerName; }
    public void setProviderName(String providerName) { this.providerName = providerName; }
    public String getCustomerId() { return customerId; }
    public void setCustomerId(String customerId) { this.customerId = customerId; }
    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }
    public LocalDate getBillingDate() { return billingDate; }
    public void setBillingDate(LocalDate billingDate) { this.billingDate = billingDate; }
    public LocalDate getDueDate() { return dueDate; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getPaymentStatus() { return paymentStatus; }
    public void setPaymentStatus(String paymentStatus) { this.paymentStatus = paymentStatus; }
}
