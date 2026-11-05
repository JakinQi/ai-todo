-- Run once on an existing database. Does not change deadlines or assignments.
ALTER TABLE tasks ADD COLUMN completed_at DATETIME DEFAULT NULL;
ALTER TABLE group_tasks ADD COLUMN completed_at DATETIME DEFAULT NULL;
ALTER TABLE group_task_steps ADD COLUMN completed_at DATETIME DEFAULT NULL;

-- Historical completion times are unknown. Keep them NULL instead of treating an edit as completion.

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
