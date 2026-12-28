package com.subsync.dao;

import com.subsync.model.Bill;
import com.subsync.util.DBConnection;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class BillDAO {
    public static final ZoneId NEPAL_ZONE = ZoneId.of("Asia/Kathmandu");

    public void ensureSchema(Connection connection) throws Exception {
        String sql = "CREATE TABLE IF NOT EXISTS bills ("
                + "bill_id INT AUTO_INCREMENT PRIMARY KEY,user_id INT NOT NULL,bill_name VARCHAR(100) NOT NULL,"
                + "category VARCHAR(50) NOT NULL,provider_name VARCHAR(100) NOT NULL,customer_id VARCHAR(100) NOT NULL,"
                + "amount DECIMAL(10,2) NOT NULL,billing_date DATE NOT NULL,due_date DATE NOT NULL,description TEXT,"
                + "payment_status VARCHAR(20) NOT NULL DEFAULT 'Unpaid',"
                + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
                + "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,"
                + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.executeUpdate();
        }
        String paymentSql = "CREATE TABLE IF NOT EXISTS bill_payments ("
                + "payment_id INT AUTO_INCREMENT PRIMARY KEY,bill_id INT NOT NULL,user_id INT NOT NULL,"
                + "amount DECIMAL(10,2) NOT NULL,payment_date DATE NOT NULL,payment_method VARCHAR(50) NOT NULL,"
                + "transaction_reference VARCHAR(100) NOT NULL,created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
                + "FOREIGN KEY (bill_id) REFERENCES bills(bill_id) ON DELETE CASCADE,"
                + "FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,"
                + "UNIQUE KEY uq_bill_transaction (transaction_reference))";
        try (PreparedStatement statement = connection.prepareStatement(paymentSql)) {
            statement.executeUpdate();
        }
    }

    public int create(int userId, Bill bill) throws Exception {
        String sql = "INSERT INTO bills (user_id,bill_name,category,provider_name,customer_id,amount,billing_date,due_date,description,payment_status) "
                + "VALUES (?,?,?,?,?,?,?,?,?,?)";
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            try (PreparedStatement statement = connection.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
                statement.setInt(1, userId);
                statement.setString(2, bill.getBillName());
                statement.setString(3, bill.getCategory());
                statement.setString(4, bill.getProviderName());
                statement.setString(5, bill.getCustomerId());
                statement.setDouble(6, bill.getAmount());
                statement.setDate(7, Date.valueOf(bill.getBillingDate()));
                statement.setDate(8, Date.valueOf(bill.getDueDate()));
                statement.setString(9, bill.getDescription());
                statement.setString(10, calculateStatus(bill.getDueDate(), false));
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    keys.next();
                    return keys.getInt(1);
                }
            }
        }
    }

    public boolean update(int userId, int billId, Bill bill) throws Exception {
        String sql = "UPDATE bills SET bill_name=?,category=?,provider_name=?,customer_id=?,amount=?,billing_date=?,due_date=?,description=?,payment_status=? "
                + "WHERE bill_id=? AND user_id=?";
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            String currentStatus;
            try (PreparedStatement select = connection.prepareStatement(
                    "SELECT payment_status FROM bills WHERE bill_id=? AND user_id=?")) {
                select.setInt(1, billId);
                select.setInt(2, userId);
                try (ResultSet result = select.executeQuery()) {
                    if (!result.next()) return false;
                    currentStatus = result.getString("payment_status");
                }
            }

            String nextStatus = "Paid".equalsIgnoreCase(currentStatus)
                    ? "Paid"
                    : calculateStatus(bill.getDueDate(), false);

            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, bill.getBillName());
                statement.setString(2, bill.getCategory());
                statement.setString(3, bill.getProviderName());
                statement.setString(4, bill.getCustomerId());
                statement.setDouble(5, bill.getAmount());
                statement.setDate(6, Date.valueOf(bill.getBillingDate()));
                statement.setDate(7, Date.valueOf(bill.getDueDate()));
                statement.setString(8, bill.getDescription());
                statement.setString(9, nextStatus);
                statement.setInt(10, billId);
                statement.setInt(11, userId);
                return statement.executeUpdate() == 1;
            }
        }
    }

    public boolean delete(int userId, int billId) throws Exception {
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM bills WHERE bill_id=? AND user_id=?")) {
            statement.setInt(1, billId);
            statement.setInt(2, userId);
            return statement.executeUpdate() == 1;
        }
    }

    public Bill findById(int userId, int billId) throws Exception {
        String sql = "SELECT * FROM bills WHERE bill_id=? AND user_id=?";
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, billId);
                statement.setInt(2, userId);
                try (ResultSet result = statement.executeQuery()) {
                    return result.next() ? map(result) : null;
                }
            }
        }
    }

    public List<Bill> findAll(int userId, String search, String category, String status, String dueFilter) throws Exception {
        StringBuilder sql = new StringBuilder("SELECT * FROM bills WHERE user_id=?");
        List<Object> values = new ArrayList<>();
        values.add(userId);
        if (notBlank(search)) {
            sql.append(" AND (bill_name LIKE ? OR provider_name LIKE ? OR customer_id LIKE ?)");
            String pattern = "%" + search.trim() + "%";
            values.add(pattern); values.add(pattern); values.add(pattern);
        }
        if (notBlank(category) && !"all".equalsIgnoreCase(category)) {
            sql.append(" AND category=?"); values.add(category.trim());
        }
        if (notBlank(status) && !"all".equalsIgnoreCase(status)) {
            sql.append(" AND payment_status=?"); values.add(normalizeStatus(status));
        }
        LocalDate today = LocalDate.now(NEPAL_ZONE);
        if ("today".equalsIgnoreCase(dueFilter)) {
            sql.append(" AND due_date=?"); values.add(today);
        } else if ("week".equalsIgnoreCase(dueFilter)) {
            sql.append(" AND due_date BETWEEN ? AND ?");
            values.add(today); values.add(today.plusDays(7));
        } else if ("overdue".equalsIgnoreCase(dueFilter)) {
            sql.append(" AND due_date<? AND payment_status<> 'Paid'"); values.add(today);
        }
        sql.append(" ORDER BY CASE WHEN payment_status='Paid' THEN 3 ELSE CASE WHEN due_date<? THEN 1 ELSE 2 END END,due_date ASC,bill_id DESC");
        values.add(today);

        List<Bill> bills = new ArrayList<>();
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            LocalDate currentDate = LocalDate.now(NEPAL_ZONE);
            refreshOverdue(connection, userId, currentDate);
            try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
                for (int i = 0; i < values.size(); i++) {
                    Object value = values.get(i);
                    if (value instanceof Integer) statement.setInt(i + 1, (Integer) value);
                    else if (value instanceof LocalDate) statement.setDate(i + 1, Date.valueOf((LocalDate) value));
                    else statement.setString(i + 1, String.valueOf(value));
                }
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) bills.add(map(result));
                }
            }
        }
        return bills;
    }

    public BillSummary summary(int userId) throws Exception {
        refreshOverdue(userId);
        String sql = "SELECT COUNT(*) total_bills,COALESCE(SUM(amount),0) total_amount,"
                + "COALESCE(SUM(CASE WHEN payment_status='Paid' THEN amount ELSE 0 END),0) paid_amount,"
                + "COALESCE(SUM(CASE WHEN payment_status<> 'Paid' THEN amount ELSE 0 END),0) unpaid_amount,"
                + "COALESCE(SUM(CASE WHEN payment_status='Overdue' THEN amount ELSE 0 END),0) overdue_amount "
                + "FROM bills WHERE user_id=?";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return new BillSummary(result.getInt("total_bills"), result.getDouble("total_amount"),
                        result.getDouble("paid_amount"), result.getDouble("unpaid_amount"), result.getDouble("overdue_amount"));
            }
        }
    }

    public record BillSummary(int totalBills, double totalAmount, double paidAmount, double unpaidAmount, double overdueAmount) {}

    public void refreshOverdue(int userId) throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            refreshOverdue(connection, userId, LocalDate.now(NEPAL_ZONE));
        }
    }

    private void refreshOverdue(Connection connection, int userId, LocalDate today) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE bills SET payment_status='Overdue' WHERE user_id=? AND payment_status='Unpaid' AND due_date<?")) {
            statement.setInt(1, userId);
            statement.setDate(2, Date.valueOf(today));
            statement.executeUpdate();
        }
    }

    public boolean recordPayment(int userId, int billId, double amount, String method, String reference) throws Exception {
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            connection.setAutoCommit(false);
            try {
                try (PreparedStatement check = connection.prepareStatement(
                        "SELECT bill_id,amount,payment_status FROM bills WHERE bill_id=? AND user_id=? FOR UPDATE")) {
                    check.setInt(1, billId); check.setInt(2, userId);
                    try (ResultSet result = check.executeQuery()) {
                        if (!result.next()) return false;
                        String status = result.getString("payment_status");
                        double billAmount = result.getDouble("amount");
                        if ("Paid".equalsIgnoreCase(status)) {
                            throw new IllegalArgumentException("This bill has already been marked as paid.");
                        }
                        if (Math.abs(billAmount - amount) > 0.005) {
                            throw new IllegalArgumentException("Payment amount must match the bill amount of NPR "
                                    + String.format(java.util.Locale.US, "%.2f", billAmount) + ".");
                        }
                    }
                }
                if (method == null || method.trim().isEmpty()) {
                    throw new IllegalArgumentException("Payment method is required.");
                }
                String safeReference = reference == null || reference.trim().isEmpty()
                        ? "BILL-" + billId + "-" + java.util.UUID.randomUUID()
                        : reference.trim();
                try (PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO bill_payments (bill_id,user_id,amount,payment_date,payment_method,transaction_reference) VALUES (?,?,?,?,?,?)")) {
                    insert.setInt(1, billId); insert.setInt(2, userId); insert.setDouble(3, amount);
                    insert.setDate(4, Date.valueOf(LocalDate.now(NEPAL_ZONE)));
                    insert.setString(5, method); insert.setString(6, safeReference);
                    insert.executeUpdate();
                }
                try (PreparedStatement update = connection.prepareStatement(
                        "UPDATE bills SET payment_status='Paid' WHERE bill_id=? AND user_id=? AND payment_status<> 'Paid'")) {
                    update.setInt(1, billId); update.setInt(2, userId);
                    if (update.executeUpdate() != 1) throw new IllegalArgumentException("Bill could not be marked as paid.");
                }
                connection.commit();
                return true;
            } catch (Exception e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        }
    }

    public List<BillPayment> payments(int userId, int billId) throws Exception {
        return paymentHistory(userId, "", "all", null, null, billId);
    }

    public List<BillPayment> paymentHistory(int userId, String search, String method,
                                             LocalDate dateFrom, LocalDate dateTo, int billId) throws Exception {
        StringBuilder sql = new StringBuilder(
                "SELECT bp.payment_id,bp.bill_id,bp.amount,bp.payment_date,bp.payment_method,bp.transaction_reference,"
                + "b.bill_name,b.provider_name,b.payment_status FROM bill_payments bp "
                + "JOIN bills b ON b.bill_id=bp.bill_id AND b.user_id=bp.user_id "
                + "WHERE bp.user_id=?");
        List<Object> values = new ArrayList<>();
        values.add(userId);

        if (search != null && !search.trim().isEmpty()) {
            sql.append(" AND b.bill_name LIKE ?");
            values.add("%" + search.trim() + "%");
        }
        if (method != null && !method.isBlank() && !"all".equalsIgnoreCase(method)) {
            sql.append(" AND bp.payment_method=?");
            values.add(method);
        }
        if (dateFrom != null) {
            sql.append(" AND bp.payment_date>=?");
            values.add(dateFrom);
        }
        if (dateTo != null) {
            sql.append(" AND bp.payment_date<=?");
            values.add(dateTo);
        }
        if (billId > 0) {
            sql.append(" AND bp.bill_id=?");
            values.add(billId);
        }
        sql.append(" ORDER BY bp.payment_date DESC,bp.payment_id DESC");

        List<BillPayment> payments = new ArrayList<>();
        try (Connection connection = DBConnection.getConnection()) {
            ensureSchema(connection);
            try (PreparedStatement statement = connection.prepareStatement(sql.toString())) {
                for (int i = 0; i < values.size(); i++) {
                    Object value = values.get(i);
                    if (value instanceof Integer) statement.setInt(i + 1, (Integer) value);
                    else if (value instanceof LocalDate) statement.setDate(i + 1, Date.valueOf((LocalDate) value));
                    else statement.setString(i + 1, String.valueOf(value));
                }
                try (ResultSet result = statement.executeQuery()) {
                    while (result.next()) payments.add(new BillPayment(
                            result.getInt("payment_id"), result.getInt("bill_id"), result.getDouble("amount"),
                            result.getDate("payment_date").toLocalDate(), result.getString("payment_method"),
                            result.getString("transaction_reference"), result.getString("bill_name"),
                            result.getString("provider_name"), result.getString("payment_status")));
                }
            }
        }
        return payments;
    }

    public PaymentHistorySummary paymentSummary(int userId) throws Exception {
        LocalDate today = LocalDate.now(NEPAL_ZONE);
        String sql = "SELECT COALESCE(SUM(amount),0) overall,"
                + "COALESCE(SUM(CASE WHEN payment_date>=? AND payment_date<=? THEN amount ELSE 0 END),0) monthly "
                + "FROM bill_payments WHERE user_id=?";
        try (Connection connection = DBConnection.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setDate(1, Date.valueOf(today.withDayOfMonth(1)));
            statement.setDate(2, Date.valueOf(today));
            statement.setInt(3, userId);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return new PaymentHistorySummary(result.getDouble("monthly"), result.getDouble("overall"));
            }
        }
    }

    public record PaymentHistorySummary(double monthly, double overall) {}

    public record BillPayment(int paymentId, int billId, double amount, LocalDate paymentDate,
                              String paymentMethod, String transactionReference,
                              String billName, String providerName, String paymentStatus) {}

    private Bill map(ResultSet result) throws Exception {
        Bill bill = new Bill(result.getInt("bill_id"), result.getInt("user_id"), result.getString("bill_name"),
                result.getString("category"), result.getString("provider_name"), result.getString("customer_id"),
                result.getDouble("amount"), result.getDate("billing_date").toLocalDate(),
                result.getDate("due_date").toLocalDate(), result.getString("description"), result.getString("payment_status"));
        return bill;
    }

    private String calculateStatus(LocalDate dueDate, boolean paid) {
        if (paid) return "Paid";
        return dueDate.isBefore(LocalDate.now(NEPAL_ZONE)) ? "Overdue" : "Unpaid";
    }

    private boolean notBlank(String value) { return value != null && !value.trim().isEmpty(); }

    private String normalizeStatus(String status) {
        if (status == null) return "Unpaid";
        switch (status.trim().toLowerCase()) { case "paid": return "Paid"; case "overdue": return "Overdue"; default: return "Unpaid"; }
    }
}
