CREATE TABLE users(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    username VARCHAR(25) NOT NULL UNIQUE,
    email VARCHAR(100) NOT NULL UNIQUE,
    password_hash VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL
);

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

CREATE TABLE tasks(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    description TEXT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'TODO',
    priority VARCHAR(20) NOT NULL DEFAULT 'MEDIUM',
    due_at DATETIME NULL,
    completed_at DATETIME NULL,
    recurrence_rule_id BIGINT NULL,
    occurrence_date DATE NULL,
    recurrence_label VARCHAR(100) NULL,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,

    INDEX idx_tasks_user_id (user_id),
    INDEX idx_tasks_user_status (user_id, status),
    INDEX idx_tasks_recurrence_rule (recurrence_rule_id),
    CONSTRAINT fk_tasks_user_id FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT fk_tasks_recurrence_rule FOREIGN KEY (recurrence_rule_id) REFERENCES task_recurrence_rules(id)
);

CREATE TABLE task_steps(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    task_id BIGINT NOT NULL,
    title VARCHAR(100) NOT NULL,
    completed TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL,
    updated_at DATETIME NOT NULL,

    INDEX idx_task_steps_task_id (task_id),
    CONSTRAINT fk_task_steps_task_id
    FOREIGN KEY (task_id) REFERENCES tasks(id)
    ON DELETE CASCADE
);

CREATE TABLE task_recurrence_steps(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    rule_id BIGINT NOT NULL,
    position INT NOT NULL,
    title VARCHAR(100) NOT NULL,
    CONSTRAINT uk_recurrence_steps_position UNIQUE (rule_id, position),
    CONSTRAINT fk_recurrence_steps_rule FOREIGN KEY (rule_id) REFERENCES task_recurrence_rules(id)
        ON DELETE CASCADE
);

-- Deleting an instance clears task_id but must never remove its reservation.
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

CREATE TABLE ai_call_logs(
    id BIGINT PRIMARY KEY AUTO_INCREMENT,
    user_id BIGINT NOT NULL,
    feature VARCHAR(50) NOT NULL,
    model VARCHAR(100) NOT NULL,
    prompt_tokens INT NOT NULL DEFAULT 0,
    completion_tokens INT NOT NULL DEFAULT 0,
    total_tokens INT NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL,
    success TINYINT(1) NOT NULL,
    error_message VARCHAR(300) NULL,
    created_at DATETIME NOT NULL,

    INDEX idx_ai_call_logs_user_created_at (user_id, created_at),
    INDEX idx_ai_call_logs_feature_created_at (feature, created_at),

    CONSTRAINT fk_ai_call_logs_user_id
    FOREIGN KEY (user_id) REFERENCES users(id)
);

CREATE TABLE task_groups(
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    description VARCHAR(500) DEFAULT NULL,
    owner_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    archived_at DATETIME DEFAULT NULL,

    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    CONSTRAINT uk_task_groups_owner_name
    UNIQUE (owner_id, name),

    CONSTRAINT fk_task_groups_owner
        FOREIGN KEY (owner_id)
        REFERENCES users(id),

    CONSTRAINT fk_task_groups_creator
        FOREIGN KEY (creator_id) REFERENCES users(id)
);

CREATE TABLE task_group_members (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'MEMBER',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    membership_version BIGINT NOT NULL DEFAULT 1,
    left_at DATETIME DEFAULT NULL,
    joined_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uk_task_group_members_group_user
        UNIQUE (group_id, user_id),

    CONSTRAINT fk_task_group_members_group
        FOREIGN KEY (group_id)
        REFERENCES task_groups(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_task_group_members_user
        FOREIGN KEY (user_id)
        REFERENCES users(id)
        ON DELETE CASCADE,

    INDEX idx_task_group_members_user_id
        (user_id)
);

CREATE TABLE task_group_invitations(
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    inviter_id BIGINT NOT NULL,
    invitee_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    recovery_snapshot VARCHAR(64) DEFAULT NULL,
    recovery_task_ids TEXT DEFAULT NULL,
    recovery_step_ids TEXT DEFAULT NULL,
    invitee_membership_version BIGINT DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME DEFAULT NULL,

    CONSTRAINT fk_task_group_invitations_group
        FOREIGN KEY (group_id)
        REFERENCES task_groups(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_task_group_invitations_inviter
        FOREIGN KEY (inviter_id)
        REFERENCES users(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_task_group_invitations_invitee
        FOREIGN KEY (invitee_id)
        REFERENCES users(id)
        ON DELETE CASCADE,

    INDEX idx_task_group_invitations_invitee_status
        (invitee_id, status),

    INDEX idx_task_group_invitations_inviter_id
        (inviter_id)
);

CREATE TABLE group_tasks(
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    assignee_id BIGINT DEFAULT NULL,
    title VARCHAR(100) NOT NULL,
    description TEXT DEFAULT NULL,
    status VARCHAR(15) NOT NULL DEFAULT 'TODO',
    priority VARCHAR(10) NOT NULL DEFAULT 'MEDIUM',
    due_at DATETIME DEFAULT NULL,
    completed_at DATETIME DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

    INDEX idx_group_tasks_group_id_status
        (group_id, status),

    INDEX idx_group_tasks_assignee_id_status
        (assignee_id, status),

    CONSTRAINT fk_group_tasks_group
        FOREIGN KEY (group_id)
        REFERENCES task_groups(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_group_tasks_creator
        FOREIGN KEY (creator_id)
        REFERENCES users(id),

    CONSTRAINT fk_group_tasks_assignee
        FOREIGN KEY (assignee_id)
        REFERENCES users(id)
);

CREATE TABLE group_task_dependencies (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    task_id BIGINT NOT NULL,
    prerequisite_task_id BIGINT NOT NULL,
    reason VARCHAR(200) NOT NULL DEFAULT '',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_group_task_dependency UNIQUE (task_id, prerequisite_task_id),
    CONSTRAINT chk_group_task_dependency_self CHECK (task_id <> prerequisite_task_id),
    CONSTRAINT fk_group_task_dependency_group FOREIGN KEY (group_id) REFERENCES task_groups(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_task_dependency_task FOREIGN KEY (task_id) REFERENCES group_tasks(id) ON DELETE CASCADE,
    CONSTRAINT fk_group_task_dependency_prerequisite FOREIGN KEY (prerequisite_task_id) REFERENCES group_tasks(id) ON DELETE CASCADE,
    INDEX idx_group_task_dependency_group (group_id),
    INDEX idx_group_task_dependency_prerequisite (prerequisite_task_id)
);

CREATE TABLE group_task_steps(
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_task_id BIGINT NOT NULL,
    creator_id BIGINT NOT NULL,
    assignee_id BIGINT DEFAULT NULL,
    title VARCHAR(100) NOT NULL,
    completed TINYINT(1) NOT NULL DEFAULT 0,
    step_order INT NOT NULL,
    completed_at DATETIME DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
        ON UPDATE CURRENT_TIMESTAMP,

    INDEX idx_group_task_id_step_order (group_task_id, step_order),
    INDEX idx_assignee_id_completed (assignee_id, completed),

    CONSTRAINT fk_group_task_steps_task
        FOREIGN KEY (group_task_id)
        REFERENCES group_tasks(id)
        ON DELETE CASCADE,

    CONSTRAINT fk_group_task_steps_creator
        FOREIGN KEY (creator_id)
        REFERENCES users(id),

    CONSTRAINT fk_group_task_steps_assignee
        FOREIGN KEY (assignee_id)
        REFERENCES users(id)
);

CREATE TABLE group_rejoin_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    handled_by BIGINT DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME DEFAULT NULL,
    INDEX idx_rejoin_group_status (group_id, status),
    INDEX idx_rejoin_user (user_id, id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (handled_by) REFERENCES users(id)
);

CREATE TABLE group_ownership_transfers (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    group_id BIGINT NOT NULL,
    from_user_id BIGINT NOT NULL,
    to_user_id BIGINT NOT NULL,
    to_membership_version BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    handled_at DATETIME DEFAULT NULL,
    INDEX idx_transfer_group_status (group_id, status),
    INDEX idx_transfer_recipient (to_user_id, id),
    INDEX idx_transfer_sender (from_user_id, id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id),
    FOREIGN KEY (from_user_id) REFERENCES users(id),
    FOREIGN KEY (to_user_id) REFERENCES users(id)
);

CREATE TABLE group_notifications (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    group_id BIGINT NOT NULL,
    type VARCHAR(50) NOT NULL,
    resource_id BIGINT DEFAULT NULL,
    message VARCHAR(500) NOT NULL,
    payload TEXT NOT NULL,
    read_at DATETIME DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_notification_user_id (user_id, id),
    FOREIGN KEY (user_id) REFERENCES users(id),
    FOREIGN KEY (group_id) REFERENCES task_groups(id)
);

CREATE TABLE today_plan_items (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    plan_date DATE NOT NULL,
    kind VARCHAR(20) NOT NULL,
    resource_id BIGINT NOT NULL,
    membership_version BIGINT DEFAULT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_today_plan_user_date_item UNIQUE (user_id, plan_date, kind, resource_id),
    CONSTRAINT fk_today_plan_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
