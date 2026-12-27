CREATE DATABASE IF NOT EXISTS subsync_db;
USE subsync_db;

CREATE TABLE IF NOT EXISTS users (
    user_id INT AUTO_INCREMENT PRIMARY KEY,
    fullname VARCHAR(100) NOT NULL,
    email VARCHAR(100) NOT NULL UNIQUE,
    password VARCHAR(255) NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    email_reminders_enabled BOOLEAN NOT NULL DEFAULT TRUE
);

-- Add this column when upgrading an existing database
ALTER TABLE users ADD COLUMN IF NOT EXISTS role VARCHAR(20) NOT NULL DEFAULT 'USER';

CREATE TABLE IF NOT EXISTS subscriptions (
    sub_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    title VARCHAR(100) NOT NULL,
    category VARCHAR(50) NOT NULL,
    amount DECIMAL(10, 2) NOT NULL,
    billing_cycle VARCHAR(20) NOT NULL,
    due_date DATE NOT NULL,
    alert_days INT DEFAULT 3,
    status VARCHAR(20) DEFAULT 'Active',
    notes TEXT,
    item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription',
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

ALTER TABLE subscriptions ADD COLUMN IF NOT EXISTS item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription';

CREATE TABLE IF NOT EXISTS payments (
    payment_id INT AUTO_INCREMENT PRIMARY KEY,
    sub_id INT NOT NULL,
    user_id INT NOT NULL,
    paid_amount DECIMAL(10, 2) NOT NULL,
    payment_date DATE NOT NULL,
    method VARCHAR(50) DEFAULT 'Other',
    FOREIGN KEY (sub_id) REFERENCES subscriptions(sub_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS categories (
    category_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    name VARCHAR(50) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_user_category (user_id, name),
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS bill_names (
    bill_name_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    name VARCHAR(100) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uq_user_bill_name (user_id, name),
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

-- Automatic email reminder history
CREATE TABLE IF NOT EXISTS notification_history (
    notification_id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    sub_id INT NOT NULL,
    notification_type VARCHAR(30) NOT NULL,
    due_date DATE NOT NULL,
    email_address VARCHAR(100) NOT NULL,
    sent_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    sent_at TIMESTAMP NULL DEFAULT NULL,
    attempted_at TIMESTAMP NULL DEFAULT NULL,
    error_details TEXT NULL,
    item_type VARCHAR(20) NOT NULL DEFAULT 'Subscription',
    UNIQUE KEY uq_reminder (user_id, sub_id, notification_type, due_date),
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    FOREIGN KEY (sub_id) REFERENCES subscriptions(sub_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS reminder_settings (
    user_id INT PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    reminder_7_days BOOLEAN NOT NULL DEFAULT TRUE,
    reminder_3_days BOOLEAN NOT NULL DEFAULT TRUE,
    reminder_1_day BOOLEAN NOT NULL DEFAULT TRUE,
    reminder_due_today BOOLEAN NOT NULL DEFAULT TRUE,
    subscription_reminders BOOLEAN NOT NULL DEFAULT TRUE,
    bill_reminders BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS bills (
    bill_id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    bill_name VARCHAR(100) NOT NULL,
    category VARCHAR(50) NOT NULL,
    provider_name VARCHAR(100) NOT NULL,
    customer_id VARCHAR(100) NOT NULL,
    amount DECIMAL(10,2) NOT NULL,
    billing_date DATE NOT NULL,
    due_date DATE NOT NULL,
    description TEXT,
    payment_status VARCHAR(20) NOT NULL DEFAULT 'Unpaid',
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    CONSTRAINT chk_bill_amount CHECK (amount >= 0),
    CONSTRAINT chk_bill_status CHECK (payment_status IN ('Paid','Unpaid','Overdue'))
);


CREATE TABLE IF NOT EXISTS bill_payments (
    payment_id INT AUTO_INCREMENT PRIMARY KEY,
    bill_id INT NOT NULL,
    user_id INT NOT NULL,
    amount DECIMAL(10,2) NOT NULL,
    payment_date DATE NOT NULL,
    payment_method VARCHAR(50) NOT NULL,
    transaction_reference VARCHAR(100) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (bill_id) REFERENCES bills(bill_id) ON DELETE CASCADE,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE,
    UNIQUE KEY uq_bill_transaction (transaction_reference)
);

CREATE INDEX idx_bills_user_due ON bills(user_id, due_date);
CREATE INDEX idx_bills_user_status ON bills(user_id, payment_status);

-- Default demo administrator (Email: sundar@example.com | Password: password123)
INSERT IGNORE INTO users (user_id, fullname, email, password, role)
VALUES (1, 'Sundar Tamang', 'sundar@example.com',
        'pbkdf2_sha256$210000$U3ViU3luY0RlbW9TYWx0MQ$Zft67IhsXB4+I4H5d8eWKQd3bXl5aaw+9eSgX2KO/rc', 'ADMIN');

INSERT IGNORE INTO categories (user_id, name)
SELECT u.user_id, defaults.name
FROM users u
CROSS JOIN (
    SELECT 'Streaming' AS name UNION ALL
    SELECT 'Internet' UNION ALL
    SELECT 'Electricity' UNION ALL
    SELECT 'Water' UNION ALL
    SELECT 'Software / Cloud' UNION ALL
    SELECT 'Membership'
) defaults;

INSERT IGNORE INTO reminder_settings (
    user_id, enabled, reminder_7_days, reminder_3_days, reminder_1_day,
    reminder_due_today, subscription_reminders, bill_reminders
)
SELECT user_id, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE, TRUE FROM users;
