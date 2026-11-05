-- Apply once to an existing database. No application startup schema migration is performed.
-- completed_at is deliberately owned by 20261104_today_plans.sql, not this migration.
CREATE TABLE task_recurrence_rules(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description VARCHAR(100) NULL,
    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    frequency VARCHAR(20) NOT NULL,
    weekday_mask INT NOT NULL DEFAULT 0,
    month_day INT NULL,
    start_date DATE NOT NULL,
    due_time TIME NULL,
    end_date DATE NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    eligible_from DATE NOT NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,
    INDEX idx_recurrence_rules_user (user_id),
    INDEX idx_recurrence_rules_status (status),
    CONSTRAINT fk_recurrence_rules_user FOREIGN KEY (user_id) REFERENCES users(id)
);

ALTER TABLE tasks MODIFY COLUMN title VARCHAR(100) NOT NULL;
ALTER TABLE tasks ADD COLUMN recurrence_rule_id BIGINT NULL;
ALTER TABLE tasks ADD COLUMN occurrence_date DATE NULL;
ALTER TABLE tasks ADD COLUMN recurrence_label VARCHAR(100) NULL;
ALTER TABLE tasks ADD INDEX idx_tasks_recurrence_rule (recurrence_rule_id);
ALTER TABLE tasks ADD CONSTRAINT fk_tasks_recurrence_rule
    FOREIGN KEY (recurrence_rule_id) REFERENCES task_recurrence_rules(id);

CREATE TABLE task_recurrence_steps(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    position INT NOT NULL,
    title VARCHAR(100) NOT NULL,
    CONSTRAINT uk_recurrence_steps_position UNIQUE (rule_id, position),
    CONSTRAINT fk_recurrence_steps_rule FOREIGN KEY (rule_id) REFERENCES task_recurrence_rules(id)
        ON DELETE CASCADE
);

CREATE TABLE task_recurrence_occurrences(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    occurrence_date DATE NOT NULL,
    task_id BIGINT NULL,
    created_at DATETIME NOT NULL,
    CONSTRAINT uk_recurrence_occurrence UNIQUE (rule_id, occurrence_date),
    CONSTRAINT fk_recurrence_occurrence_rule FOREIGN KEY (rule_id) REFERENCES task_recurrence_rules(id),
    CONSTRAINT fk_recurrence_occurrence_task FOREIGN KEY (task_id) REFERENCES tasks(id)
        ON DELETE SET NULL
);
