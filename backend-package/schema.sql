CREATE DATABASE IF NOT EXISTS campus_print
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE campus_print;

CREATE TABLE IF NOT EXISTS Users (
    user_id INT UNSIGNED NOT NULL AUTO_INCREMENT,
    full_name VARCHAR(100) NOT NULL,
    email VARCHAR(254) NOT NULL,
    phone VARCHAR(30) NOT NULL,
    username VARCHAR(50) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    role ENUM('staff_requester', 'print_operator') NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id),
    UNIQUE KEY uq_users_email (email),
    UNIQUE KEY uq_users_phone (phone),
    UNIQUE KEY uq_users_username (username)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS PrintRequests (
    request_id INT UNSIGNED NOT NULL AUTO_INCREMENT,
    requester_id INT UNSIGNED NOT NULL,
    document_title VARCHAR(255) NOT NULL,
    page_count INT UNSIGNED NOT NULL,
    copies INT UNSIGNED NOT NULL,
    print_mode ENUM('black_and_white', 'colour') NOT NULL,
    file_path VARCHAR(255) NOT NULL,
    status ENUM('pending', 'in_progress', 'ready') NOT NULL DEFAULT 'pending',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    deleted_at DATETIME NULL DEFAULT NULL,
    PRIMARY KEY (request_id),
    KEY idx_requests_requester (requester_id),
    KEY idx_requests_active (deleted_at, status, created_at),
    CONSTRAINT fk_requests_requester
        FOREIGN KEY (requester_id) REFERENCES Users(user_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS ApiTokens (
    token_id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id INT UNSIGNED NOT NULL,
    token_hash CHAR(64) NOT NULL,
    expires_at DATETIME NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (token_id),
    UNIQUE KEY uq_api_tokens_hash (token_hash),
    KEY idx_api_tokens_expiry (expires_at),
    CONSTRAINT fk_tokens_user
        FOREIGN KEY (user_id) REFERENCES Users(user_id)
        ON UPDATE RESTRICT ON DELETE RESTRICT
) ENGINE=InnoDB;

INSERT INTO Users (full_name, email, phone, username, password_hash, role)
VALUES
    ('Staff Requester', 'requester@example.com', '0700000001', 'requester',
     '$2y$10$jhMR/Ji4JioBAG.LIEcc6O3K3wo37ijmVP7LiMQ//kG71/.hUEspS', 'staff_requester'),
    ('Print Operator', 'operator@example.com', '0700000002', 'operator',
     '$2y$10$5rqkqLaoE21tagkzaYfNeOrY/Opsw3OV3R39/T5QCiEIh/2Zk99xq', 'print_operator')
ON DUPLICATE KEY UPDATE username = VALUES(username);
